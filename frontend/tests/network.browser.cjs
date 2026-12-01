// Run against the production Pages export. All API traffic is intercepted.
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const http = require('node:http');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');

const base = '/AI_Calendar_App_Personal';
const root = path.resolve(__dirname, '../out');
const mime = { '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css',
  '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon' };
const server = http.createServer(async (req, res) => {
  try {
    const pathname = decodeURIComponent(new URL(req.url, 'http://localhost').pathname);
    if (!pathname.startsWith(base + '/')) { res.writeHead(404).end(); return; }
    let filename = path.resolve(root, '.' + pathname.slice(base.length));
    if (!filename.startsWith(root + path.sep)) { res.writeHead(404).end(); return; }
    if ((await fs.stat(filename)).isDirectory()) filename = path.join(filename, 'index.html');
    res.writeHead(200, { 'Content-Type': mime[path.extname(filename)] || 'application/octet-stream' });
    res.end(await fs.readFile(filename));
  } catch { res.writeHead(404).end(); }
});

async function run() {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const origin = process.env.BROWSER_SITE_ORIGIN || `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({
    headless: true, executablePath: process.env.BROWSER_EXECUTABLE_PATH || undefined,
  });
  const results = [];
  async function scenario(name, check, behavior = {}, refreshOnly = false) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const counts = {};
    await context.addInitScript(refreshOnly => {
      if (sessionStorage.getItem('fixture-initialized')) return;
      sessionStorage.setItem('fixture-initialized', '1');
      if (!refreshOnly) localStorage.setItem('access_token', 'fixture-access');
      localStorage.setItem('refresh_token', 'fixture-refresh');
    }, refreshOnly);
    await context.route('**/*', async route => {
      const url = new URL(route.request().url());
      if (url.origin === origin) return route.continue();
      if (url.origin !== 'https://adm1.tail8308a5.ts.net') return route.abort();
      const key = url.pathname;
      const count = counts[key] = (counts[key] || 0) + 1;
      const reply = (data, status = 200) => route.fulfill({
        status, contentType: 'application/json',
        headers: { 'Access-Control-Allow-Origin': '*' }, body: JSON.stringify(data),
      });
      if (behavior[key]) return behavior[key](route, reply, count);
      const fixtures = {
        '/api/auth/me': { id: 7, email: 'fixture@example.com', name: 'Fixture User' },
        '/api/auth/mfa/status': { enabled: false, recovery_codes_remaining: 0 },
        '/api/auth/refresh': { access_token: 'refreshed-access', refresh_token: 'refreshed-token' },
        '/api/events': [], '/api/notes': [], '/api/notifications': [],
        '/api/analytics': { total_events: 0, by_type: [], daily_activity: [], total_notes: 0 },
        '/api/ai/analyze': { analysis: 'Fixture analysis' },
      };
      if (!(key in fixtures)) return route.abort();
      return reply(fixtures[key]);
    });
    const page = await context.newPage();
    page.setDefaultTimeout(10000);
    try {
      await check(page, counts, origin);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true,
        'Mobile screen must not overflow horizontally');
      results.push(name);
      console.log('PASS', name);
    } finally { await context.close(); }
  }
  try {
    let profileOffline = true;
    await scenario('agent keeps session on profile failure and recovers with Retry', async (page, counts) => {
      await page.goto(origin + base + '/agent/');
      await page.getByRole('button', { name: 'Повторить загрузку профиля' }).waitFor();
      assert.equal(counts['/api/auth/me'], 3);
      assert.match(page.url(), /\/agent\/$/);
      assert.equal(await page.evaluate(() => localStorage.getItem('access_token')), 'fixture-access');
      assert.equal(await page.locator('#agent-question').isEnabled(), true);
      profileOffline = false;
      await page.getByRole('button', { name: 'Повторить загрузку профиля' }).click();
      await page.getByText('Fixture User', { exact: true }).first().waitFor({ state: 'attached' });
      assert.equal(counts['/api/auth/me'], 4);
      await page.getByRole('alert').filter({ hasText: 'Не удалось загрузить профиль' }).waitFor({ state: 'hidden' });
    }, { '/api/auth/me': (route, reply) => profileOffline ? route.abort() : reply({ name: 'Fixture User' }) });

    await scenario('notes recover from initial 503 while an optional profile fails', async (page, counts) => {
      await page.goto(origin + base + '/notes/');
      await page.getByRole('heading', { name: 'Fixture note' }).waitFor();
      assert.equal(counts['/api/notes'], 2);
      assert.match(page.url(), /\/notes\/$/);
    }, {
      '/api/auth/me': route => route.abort(),
      '/api/notes': (route, reply, count) => count === 1 ? reply({ detail: 'Busy' }, 503)
        : reply([{ id: 1, user_id: 7, title: 'Fixture note', text: 'Visible data', created_at: '2026-11-23' }]),
    });

    await scenario('security loads independently from profile availability', async page => {
      await page.goto(origin + base + '/security/');
      await page.getByText('Пока отключена.', { exact: true }).waitFor();
      await page.getByRole('button', { name: 'Настроить аутентификатор' }).waitFor();
      assert.match(page.url(), /\/security\/$/);
    }, { '/api/auth/me': route => route.abort() });

    let analyticsOffline = true;
    await scenario('analytics preserves its error until a scoped retry succeeds', async (page, counts) => {
      await page.goto(origin + base + '/analytics/');
      await page.getByRole('button', { name: 'Повторить', exact: true }).waitFor();
      assert.equal(counts['/api/analytics'], 3);
      analyticsOffline = false;
      await page.getByRole('button', { name: 'Повторить', exact: true }).click();
      await page.getByText('Всего событий', { exact: true }).waitFor();
      assert.equal(counts['/api/analytics'], 4);
    }, { '/api/analytics': (route, reply) => analyticsOffline ? route.abort()
      : reply({ total_events: 0, by_type: [], daily_activity: [], total_notes: 0 }) });

    await scenario('calendar retries the initial events network failure', async (page, counts) => {
      await page.goto(origin + base + '/dashboard/');
      await page.getByRole('button', { name: 'Предыдущий период' }).waitFor();
      await page.waitForFunction(() => !document.body.textContent.includes('Загрузка'));
      assert.equal(counts['/api/events'], 2);
      assert.equal(await page.getByRole('alert').filter({ hasText: 'Не удалось загрузить календарь' }).count(), 0);
    }, { '/api/events': (route, reply, count) => count === 1 ? route.abort() : reply([]) });

    await scenario('refresh-only agent navigation restores a session once', async (page, counts) => {
      await page.goto(origin + base + '/agent/');
      await page.getByText('Fixture User', { exact: true }).first().waitFor({ state: 'attached' });
      assert.match(page.url(), /\/agent\/$/);
      assert.equal(counts['/api/auth/refresh'], 1);
    }, {}, true);

    await scenario('agent mutation failure preserves draft and is sent only once', async (page, counts) => {
      await page.goto(origin + base + '/agent/');
      await page.locator('#agent-question').fill('Keep this draft');
      await page.getByRole('button', { name: 'Отправить', exact: true }).click();
      await page.getByRole('alert').filter({ hasText: 'Unavailable' }).waitFor();
      assert.equal(counts['/api/agent/chat'], 1);
      assert.equal(await page.locator('#agent-question').inputValue(), 'Keep this draft');
    }, { '/api/agent/chat': (route, reply) => reply({ detail: 'Unavailable' }, 503) });

    await scenario('revoked refresh redirects within the Pages base path', async (page, counts) => {
      await page.goto(origin + base + '/agent/');
      await page.waitForURL(origin + base + '/auth/');
      assert.equal(await page.evaluate(() => localStorage.getItem('refresh_token')), null);
      assert.equal(counts['/api/auth/refresh'], 1);
    }, {
      '/api/auth/me': (route, reply) => reply({}, 401),
      '/api/notifications': (route, reply) => reply({}, 401),
      '/api/auth/refresh': (route, reply) => reply({}, 401),
    });
    console.log(`${results.length} browser scenarios passed`);
  } finally { await browser.close(); }
}

run().catch(error => { console.error(error); process.exitCode = 1; })
  .finally(() => server.close());
