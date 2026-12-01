const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { test, beforeEach, afterEach } = require('node:test');
const ts = require('typescript');

require.extensions['.ts'] = (module, filename) => {
  const output = ts.transpileModule(fs.readFileSync(filename, 'utf8'), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
  });
  module._compile(output.outputText, filename);
};

const apiPath = path.resolve(__dirname, '../src/lib/api.ts');
const nativeTimeout = global.setTimeout;
const nativeFetch = global.fetch;
let api, storage, redirects;
const json = (status, data) => new Response(JSON.stringify(data), { status });
const deferred = () => {
  let resolve;
  const promise = new Promise(done => { resolve = done; });
  return { promise, resolve };
};
const tick = () => new Promise(setImmediate);
const kind = expected => error => error instanceof api.ApiError && error.kind === expected;

beforeEach(() => {
  storage = new Map();
  redirects = [];
  global.window = { location: { assign: url => redirects.push(url) } };
  global.localStorage = {
    getItem: key => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, String(value)),
    removeItem: key => storage.delete(key),
  };
  process.env.NEXT_PUBLIC_APP_BASE_PATH = '/AI_Calendar_App_Personal';
  global.setTimeout = (fn, ms, ...args) => nativeTimeout(fn, [250, 750].includes(ms) ? 0 : ms, ...args);
  delete require.cache[apiPath];
  api = require(apiPath);
  api.tokens.set('old-access', 'old-refresh');
});

afterEach(() => {
  global.setTimeout = nativeTimeout;
  global.fetch = nativeFetch;
  delete global.window;
  delete global.localStorage;
});

test('GET retries a transient connection failure and omits bodyless Content-Type', async () => {
  let calls = 0;
  global.fetch = async (url, options) => {
    assert.equal(options.headers.has('Content-Type'), false);
    assert.equal(options.headers.get('Authorization'), 'Bearer old-access');
    if (++calls === 1) throw new TypeError('NetworkError');
    return json(200, { name: 'Recovered' });
  };
  assert.equal((await api.apiGetMe()).name, 'Recovered');
  assert.equal(calls, 2);
  assert.deepEqual(redirects, []);
});

test('offline GET stops after three attempts and a later manual retry recovers', async () => {
  let calls = 0;
  global.fetch = async () => { calls++; throw new TypeError('offline'); };
  await assert.rejects(api.apiGetMe(), kind('network'));
  assert.equal(calls, 3);
  assert.equal(api.tokens.getRefresh(), 'old-refresh');
  assert.deepEqual(redirects, []);
  global.fetch = async () => json(200, { name: 'Online' });
  assert.equal((await api.apiGetMe()).name, 'Online');
});

test('GET timeout covers the response body and preserves credentials', async () => {
  global.setTimeout = (fn, ms, ...args) => nativeTimeout(fn, 0, ...args);
  let calls = 0;
  global.fetch = async (url, options) => {
    calls++;
    return { status: 200, ok: true, text: () => new Promise((resolve, reject) => {
      options.signal.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')));
    }) };
  };
  await assert.rejects(api.apiGetMe(), kind('timeout'));
  assert.equal(calls, 3);
  assert.equal(api.tokens.getAccess(), 'old-access');
  assert.deepEqual(redirects, []);
});

test('only selected transient HTTP errors are retried', async () => {
  let calls = 0;
  global.fetch = async () => ++calls < 3 ? json(503, { detail: 'Busy' }) : json(200, {});
  await api.apiGetMe();
  assert.equal(calls, 3);
  calls = 0;
  global.fetch = async () => { calls++; return json(500, { detail: 'Failure' }); };
  await assert.rejects(api.apiGetMe(), error => error.kind === 'http' && error.status === 500);
  assert.equal(calls, 1);
});

test('empty or invalid successful responses are protocol errors without session loss', async () => {
  for (const body of ['', '<html>gateway page</html>']) {
    let calls = 0;
    global.fetch = async () => { calls++; return new Response(body, { status: 200 }); };
    await assert.rejects(api.apiGetMe(), kind('protocol'));
    assert.equal(calls, 1);
    assert.equal(api.tokens.getRefresh(), 'old-refresh');
    assert.deepEqual(redirects, []);
  }
});

test('unsafe mutations are never automatically repeated after network or gateway failure', async () => {
  for (const failure of ['network', 'gateway']) {
    let calls = 0;
    global.fetch = async () => {
      calls++;
      if (failure === 'network') throw new TypeError('offline');
      return json(503, { detail: 'Unavailable' });
    };
    await assert.rejects(api.apiCreateNote({ title: 'Draft', text: 'Keep me' }));
    assert.equal(calls, 1);
    assert.equal(api.tokens.getRefresh(), 'old-refresh');
  }
});

test('concurrent expired-access requests share one refresh', async () => {
  const refresh = deferred();
  let refreshCalls = 0;
  global.fetch = async (url, options) => {
    if (url.endsWith('/refresh')) { refreshCalls++; return refresh.promise; }
    return options.headers.get('Authorization') === 'Bearer old-access'
      ? json(401, {}) : json(200, { name: 'Current', enabled: true });
  };
  const pending = Promise.all([api.apiGetMe(), api.apiMfaStatus()]);
  await tick();
  assert.equal(refreshCalls, 1);
  refresh.resolve(json(200, { access_token: 'new-access', refresh_token: 'new-refresh' }));
  const result = await pending;
  assert.equal(result[0].name, 'Current');
  assert.equal(result[1].enabled, true);
  assert.equal(refreshCalls, 1);
});

test('late old-access 401 uses an already refreshed session', async () => {
  const late = deferred();
  let refreshCalls = 0;
  global.fetch = async (url, options) => {
    if (url.endsWith('/refresh')) {
      refreshCalls++;
      return json(200, { access_token: 'new-access', refresh_token: 'new-refresh' });
    }
    if (options.headers.get('Authorization') === 'Bearer new-access') return json(200, {});
    return url.endsWith('/status') ? late.promise : json(401, {});
  };
  const first = api.apiGetMe();
  const second = api.apiMfaStatus();
  await first;
  late.resolve(json(401, {}));
  await second;
  assert.equal(refreshCalls, 1);
});

test('refresh offline and server errors preserve the session without redirect', async () => {
  for (const failure of ['offline', 'server', 'malformed']) {
    global.fetch = async url => {
      if (!url.endsWith('/refresh')) return json(401, {});
      if (failure === 'offline') throw new TypeError('offline');
      return failure === 'server' ? json(503, {}) : json(200, {});
    };
    await assert.rejects(api.apiGetMe());
    assert.equal(api.tokens.getAccess(), 'old-access');
    assert.equal(api.tokens.getRefresh(), 'old-refresh');
    assert.deepEqual(redirects, []);
  }
});

test('confirmed invalid refresh clears only the current session and respects Pages basePath', async () => {
  global.fetch = async () => json(401, {});
  await assert.rejects(api.apiGetMe(), kind('auth'));
  assert.equal(api.tokens.hasSession(), false);
  assert.deepEqual(redirects, ['/AI_Calendar_App_Personal/auth/']);
});

test('refresh-only stored sessions can load protected pages', async () => {
  storage.delete('access_token');
  const calls = [];
  global.fetch = async (url, options) => {
    calls.push(url);
    if (url.endsWith('/refresh')) return json(200, { access_token: 'restored', refresh_token: 'rotated' });
    assert.equal(options.headers.get('Authorization'), 'Bearer restored');
    return json(200, { name: 'Restored' });
  };
  assert.equal(api.tokens.hasSession(), true);
  assert.equal((await api.apiGetMe()).name, 'Restored');
  assert.equal(calls.length, 2);
  assert.ok(calls[0].endsWith('/refresh'));
});

for (const status of [200, 401]) {
  test(`stale refresh ${status} cannot replace or clear a newer login/MFA session`, async () => {
    const refresh = deferred();
    global.fetch = async url => url.endsWith('/refresh') ? refresh.promise : json(401, {});
    const pending = api.apiGetMe();
    const rejected = assert.rejects(pending, kind('session-changed'));
    await tick();
    api.tokens.set('mfa-access', 'mfa-refresh');
    refresh.resolve(json(status, { access_token: 'obsolete', refresh_token: 'obsolete-refresh' }));
    await rejected;
    assert.equal(api.tokens.getAccess(), 'mfa-access');
    assert.equal(api.tokens.getRefresh(), 'mfa-refresh');
    assert.deepEqual(redirects, []);
  });
}

test('logout during refresh cannot resurrect credentials', async () => {
  const refresh = deferred();
  global.fetch = async url => url.endsWith('/refresh') ? refresh.promise : json(401, {});
  const rejected = assert.rejects(api.apiGetMe(), kind('session-changed'));
  await tick();
  api.tokens.clear();
  refresh.resolve(json(200, { access_token: 'obsolete', refresh_token: 'obsolete-refresh' }));
  await rejected;
  assert.equal(api.tokens.hasSession(), false);
  assert.deepEqual(redirects, []);
});

test('new login using the same token strings still supersedes an old refresh', async () => {
  const refresh = deferred();
  global.fetch = async url => url.endsWith('/refresh') ? refresh.promise : json(401, {});
  const rejected = assert.rejects(api.apiGetMe(), kind('session-changed'));
  await tick();
  api.tokens.set('old-access', 'old-refresh');
  refresh.resolve(json(401, {}));
  await rejected;
  assert.equal(api.tokens.getAccess(), 'old-access');
  assert.deepEqual(redirects, []);
});

test('public login errors never refresh, clear or send the existing bearer token', async () => {
  let calls = 0;
  global.fetch = async (url, options) => {
    calls++;
    assert.ok(url.endsWith('/login'));
    assert.equal(options.headers.has('Authorization'), false);
    return json(401, { detail: 'Incorrect password' });
  };
  await assert.rejects(api.apiLogin('test@example.com', 'bad'), error => error.kind === 'http');
  assert.equal(calls, 1);
  assert.equal(api.tokens.getAccess(), 'old-access');
  assert.deepEqual(redirects, []);
});

test('mutation 401 can refresh credentials but requires an explicit resubmission', async () => {
  let mutations = 0;
  global.fetch = async url => {
    if (url.endsWith('/refresh')) return json(200, { access_token: 'new', refresh_token: 'new-refresh' });
    mutations++;
    return json(401, { detail: 'Invalid code' });
  };
  await assert.rejects(api.apiMfaEnable('123456'), error => error.kind === 'http' && error.status === 401);
  assert.equal(mutations, 1);
  assert.equal(api.tokens.getAccess(), 'new');
  assert.deepEqual(redirects, []);
});

test('successful data from an old account is discarded after a session change', async () => {
  const oldData = deferred();
  global.fetch = () => oldData.promise;
  const rejected = assert.rejects(api.apiGetMe(), kind('session-changed'));
  api.tokens.set('other-account', 'other-refresh');
  oldData.resolve(json(200, { name: 'Old account' }));
  await rejected;
});
