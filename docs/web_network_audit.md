# Web network and session audit — 24 November 2026

Stage 1 frontend changes were made against `codex/password-recovery` at `773f909`. The changes are ready for the coordinating agent's review and deployment.

The previous shared API client converted every refresh failure into a false result, cleared both stored tokens and navigated to login. This included offline failures and server errors. The assistant page also redirected to login whenever its profile request failed. All five protected pages checked only the access token, which rejected an otherwise recoverable refresh-only session. These behaviors were confirmed in the current source before editing.

The shared client now exposes `ApiError` categories for network, timeout, HTTP, authentication, changed-session and malformed-response failures. Temporary failures preserve credentials. A confirmed 401 from the current refresh credential clears that session and redirects through the configured Pages base path. Missing credentials also lead to login. Login, registration, MFA verification and password recovery use public requests without an existing bearer token.

Concurrent expired-access requests in the same tab share one refresh promise. Each login or MFA token replacement gets a new local session identifier. Refresh updates compare the original identifier and token pair before storing or clearing anything. Late refresh responses and old-account data are rejected after another login, MFA update or logout. Existing stored token pairs are assigned an identifier on first use. These storage comparisons are not an atomic cross-tab lock; multi-tab contention has not been browser-tested.

Ordinary GET requests retry network failures, timeouts and HTTP 502/503/504 at most twice, with 250 ms and 750 ms backoff. Each attempt has a 15-second timeout covering headers and body. Authentication recovery permits one further GET using refreshed credentials. Refresh requests have a 20-second timeout. Existing long-running AI analysis retains its 120-second timeout and single attempt. Mutations are sent once; after an authentication refresh the user must explicitly resubmit the action. Bodyless requests omit `Content-Type`. Bearer authorization can still require a browser CORS preflight.

The assistant page retains its session and draft when profile loading fails, displays the error and offers a profile retry. Notes and analytics retry their data requests without reloading the document. Calendar, notes, analytics and security keep their optional profile lookup separate from primary data. Every protected guard accepts a stored refresh token when the access token is absent.

Verification passed.

- `npm test` ran 18 deterministic fetch/storage tests covering offline and body timeout behavior, bounded retries, concurrent refresh, late 401s, refresh-only sessions, revoked credentials, newer-login/MFA races, logout, malformed responses and mutation safety.
- TypeScript checking passed. The production `PAGES_BUILD=1` build exported all 12 pages with the `/AI_Calendar_App_Personal` base path.
- Eight browser scenarios passed in headless Edge at 390 × 844 against the production export. They covered assistant profile failure and recovery, initial notes/calendar failures, analytics retry, independent security loading, refresh-only navigation, preserved mutation drafts and revoked-session routing. Every API response was intercepted with synthetic fixtures.
- The build reported an outdated Browserslist database. Existing dependency vulnerabilities remain a separate project issue.

Run the unit suite and Pages build from `frontend`.

```powershell
npm test
$env:PAGES_BUILD='1'
$env:NEXT_PUBLIC_API_URL='https://adm1.tail8308a5.ts.net'
npm run build
```

The browser test uses an installed Playwright module and browser. Set `PLAYWRIGHT_MODULE_PATH` to the module directory if it is outside frontend dependencies, and optionally `BROWSER_EXECUTABLE_PATH` to the installed Chromium/Edge executable. Then run `npm run test:browser`. It starts a temporary local static server, intercepts external requests, and closes its server and browser when finished.

Live Firefox/Funnel transport behavior remains to be verified by the coordinating agent after review and deployment. These checks establish the frontend's recovery and session behavior under injected failures. They do not establish the cause or elimination of intermittent failures on the public network.
