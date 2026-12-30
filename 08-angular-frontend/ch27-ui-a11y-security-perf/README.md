# Lab 27 — UI Architecture, Accessibility, Security and Performance

Companion code for **Chapter 27** of *Java Full-Stack Engineering* (DigiTechGenAI). Fourth of five chapters towards
milestone **M8: FinFlow Angular UI**.
Repository path: `08-angular-frontend/ch27-ui-a11y-security-perf`

> **Educational simulation.** FinFlow is not banking software. No real money moves, and all names, accounts and
> amounts are fictional. The default build talks to a small mock of the Chapter 20 API and uses a simulated sign-in.
> The stack build signs in at a local Keycloak with the realm's demo users, whose passwords are local test data.
> The security headers are sent by `tools/serve.mjs`, a stand-in for a production web server. Real banking front
> ends need an independent security review.

## Objective

The whole transaction history a page at a time (the API's cursor; scenario 4), in an accessible table that also
works at 320 CSS pixels. No HTML sinks; the app served with a Content-Security-Policy and Trusted Types, proven
enforced in Chromium. The transfer page lazy, and budgets on the first download. Token renewal tested on the
real stack.

## What is here

| Path | Contents |
|---|---|
| `src/app/accounts/statement.store.ts` | First page through `resource()`; `loadMore()` with the cursor, aborted on account change, late answers dropped, no duplicates |
| `src/app/accounts/account-activity.ts`, `src/app/ui/statement-table.ts` | **Load older activity** (`aria-disabled` while loading), one `role="status"` sentence per page, focus to the closing sentence; caption, `scope`, `numeric` columns, `aria-busy` |
| `src/app/app.routes.ts` | `transfers/new` is now lazy (`loadComponent`) |
| `src/app/core/session.ts`, `src/app/pages/status-pages.ts` | Scenario 8: after a 401, the signed-out page says the request was not carried out |
| `src/libs/finflow-client/` | Chapter 23's client, byte for byte (SHA-256 checked) |
| `src/**/*.spec.ts` | 94 unit and component tests (Vitest, jsdom), 14 files |
| `e2e/routes.spec.js`, `e2e/transfers.spec.js` | Chapters 25–26's Chromium tests |
| `e2e/history.spec.js` | History by keyboard with axe, cursor requests, busy state, 320 px reflow, 24 px buttons |
| `e2e/security.spec.js` | The headers, no CSP violation in use, two blocked attempts (positive control), the transfer code loaded only when needed |
| `e2e/stack/journey.spec.js` | Chapter 26's journey, now under the CSP, plus the real API's keyset paging |
| `e2e/stack/renewal.spec.js` | Token renewal with the refresh token, about 6 minutes (`npm run test:stack:renewal`) |
| `tools/serve.mjs` | Now sends `Content-Security-Policy`, `Referrer-Policy` and `X-Content-Type-Options` with every file of the app |
| `tools/mock-api.mjs` | 40 older entries for Asha's USD account: 45 in all, three pages |
| `tools/check-sources.mjs` | Rule 7: no `innerHTML`, `outerHTML`, `insertAdjacentHTML`, `document.write`, `eval`, `new Function`, `bypassSecurityTrust*`. Rule 8: no static import of the transfer code |
| `tools/bundle-report.mjs` | Initial and lazy JavaScript by package (shares of the stats file, applied to the real file sizes) |
| `starter/src/` | The app with six faults (workspace project `finflow-web-starter`); spec files identical to the solution's. **Its checks are meant to fail.** |

## Tested versions (21 December 2026, Windows 11 only)

| Tool | Version |
|---|---|
| Node.js | 24.24.0, npm 11.21.3 |
| Angular | 22.3.4 (`@angular/cli` and `@angular/build` 22.3.2) |
| angular-auth-oidc-client | 22.0.3 |
| RxJS | 7.8.2 |
| TypeScript | 6.0.3 |
| Vitest / jsdom | 5.1.2 / 31.3.0 |
| @playwright/test | 1.66.0 (Chromium 160.0.8195.19) |
| @axe-core/playwright | 4.14.1 |
| Stack (Chapter 20) | Keycloak 26.8.2, PostgreSQL 18.7, WireMock 3.13.2, `finflow-api:20.0.0` |

macOS and Linux have not been tested.

## Run it

```powershell
npm ci
npx playwright install chromium   # once, if Playwright's Chromium is not installed yet
npm test                          # source checks, 94 unit tests, production build, 50 Chromium tests
```

What is in the bundle:

```powershell
npm run report:bundle
```

To use the app with the mock (simulated customer Asha), run the mock in one terminal and the dev server in another,
then open http://localhost:4200/accounts/aaaaaaaa-0000-4000-8000-000000000001. The dev server sends no security
headers; `npm test` checks them on the built app.

```powershell
npm run mock
```

```powershell
npm start
```

### Against the real stack (local only)

1. Start Chapter 20's stack from its lab folder, with the jar built first (see that lab's README). If ports 8080 or
   5432 are taken on your machine, move them; the values below are the ones used for this README.

   ```powershell
   $env:FINFLOW_DB_PORT = '55432'; $env:FINFLOW_API_PORT = '18080'; $env:FINFLOW_MGMT_PORT = '18081'; docker compose --profile app up -d --build
   ```

2. In this folder, run the journey. It needs the API's port and the realm's demo password, read from the realm file:

   ```powershell
   $env:FINFLOW_API_PORT = '18080'; $env:FINFLOW_REALM_FILE = '<path to the Chapter 20 lab>/keycloak/finflow-realm.json'; npm run test:stack
   ```

   It builds the stack configuration and serves it at **http://localhost:4200** (exactly: the only redirect URI the
   realm allows for `finflow-web`), with `/api` passed to the API and Keycloak allowed in `connect-src`. If your
   Keycloak is not at `http://localhost:8180`, set `FINFLOW_KEYCLOAK_ORIGIN`.

3. Optionally, with the same variables, the renewal test (it waits 330 seconds on purpose):

   ```powershell
   npm run test:stack:renewal
   ```

4. Stop the stack from Chapter 20's folder with `docker compose --profile app down -v` (`-v` also deletes its
   database volume).

Against the starter:

```powershell
npm run check:starter             # expected: 2 problems (innerHTML, static import of the transfer page)
npm run test:unit:starter         # expected: 10 of 94 fail
```

## Expected results

- `✔ client identical to Chapter 23 (15 files); 33 app sources follow the rules`
- `Test Files  14 passed (14)`, `Tests  94 passed (94)`
- Build: `Initial total | 448.21 kB | 111.02 kB`, lazy `transfer-page` 58.91 kB (exact sizes vary slightly between
  builds); budgets: initial 455 kB warning / 470 kB error, `transfer-page` 65 kB / 75 kB
- `50 passed`
- `npm test` took about 85 s on the author's laptop.
- `npm run test:stack`: `1 passed` (twice); `npm run test:stack:renewal`: `1 passed` (5.6 min, once); both on the
  author's machine, with the stack on ports 18080 and 55432.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| The built app is unstyled under a strict CSP | Critical-CSS inlining adds an inline `<script>` that `script-src 'self'` blocks | Keep `optimization.styles.inlineCritical: false` (both shipping configurations) |
| `This document requires 'TrustedHTML' assignment` in the console | Code assigned a string to `innerHTML` or a similar sink | Show text by interpolation; the source check names the file |
| Signed out about 5 minutes after signing in, on the stack | Renewal failed, for example because Keycloak is not in `connect-src` | Set `FINFLOW_KEYCLOAK_ORIGIN`; run `npm run test:stack:renewal` |
| `transfer-page exceeded maximum budget` | The transfer chunk grew | Measure with `npm run report:bundle` before raising a budget |
| Focus jumps to the top after the last page | The button that had focus was removed | Keep the `afterNextRender` focus move in `account-activity.ts` |
| A unit test times out only on the first run after a change | Vitest's 5-second timeout during a cold compile | Run again |
| `ng test` prints failures you did not expect | With no project name it runs the starter too | Use the npm scripts, which name the project |

The first two rows describe what the CSP rules imply. The lab's code avoids both, and neither was reproduced for
this README.

## Exercises

See section 27.10 of the chapter: (a) fix the starter; (b) a transfer's details with its reference, the client
operation added in its own package; (c) the OIDC library out of the mock build, or a date-range filter designed API
first. Exercises (b) and (c) have no reference solutions.
