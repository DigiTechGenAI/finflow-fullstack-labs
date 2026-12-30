# Lab 26 — RxJS, Reactive Forms, HTTP Communication and Sign-In

Companion code for **Chapter 26** of *Java Full-Stack Engineering* (DigiTechGenAI). Third of five chapters towards
milestone **M8: FinFlow Angular UI**.
Repository path: `08-angular-frontend/ch26-rxjs-forms-http`

> **Educational simulation.** FinFlow is not banking software. No real money moves, and all names, accounts and
> amounts are fictional. The default build talks to a small mock of the Chapter 20 API and uses a simulated sign-in.
> The stack build signs in at a local Keycloak with the realm's demo users, whose passwords are local test data.
> Real banking front ends need an independent security review, and usually a Backend-for-Frontend (chapter, 26.4).

## Objective

Real sign-in (Authorization Code + PKCE at Keycloak, tokens in memory), every API call through `HttpClient` and
three interceptors (token for the API's origin only, W3C `traceparent`, 401 ends the session), and a typed reactive
transfer form: review, send once (`exhaustMap`), one idempotency key per reviewed transfer, "We don't know yet" with
a safe **Check again**, and the API's refusals on the field they are about.

## What is here

| Path | Contents |
|---|---|
| `src/app/core/http.ts` | `fetchThroughHttpClient` (the client's `fetch`, through `HttpClient`) and the interceptors `bearerToken`, `traceContext`, `sessionEnd` |
| `src/app/core/auth.ts`, `sign-in.ts`, `oidc-storage.ts` | `AUTH` with `OidcAuth` and `SimulatedAuth`; the OIDC configuration; `SplitSecurityStorage` (tokens in memory, sign-in-in-progress values in `sessionStorage`) |
| `src/app/core/session.ts` | `SessionStore`, now reading from `AUTH`; `signIn`, `signOut`, `end` |
| `src/app/transfers/` | `transfer-rules.ts` (typed form, `parseAmount`, cross-field rules), `transfer.store.ts` (steps, key, `exhaustMap`), `transfer-page.ts`, `payees.ts` (configured payees: a simulation) |
| `src/environments/` | `environment.ts` (mock, simulated sign-in) and `environment.stack.ts` (Keycloak, real API) |
| `src/libs/finflow-client/` | Chapter 23's client, byte for byte (SHA-256 checked) |
| `src/testing/fakes.ts` | Fake client from recorded Chapter 20 responses; `provideFakeFinflow`, and `provideHttpFinflow` (real client, interceptors, `HttpTestingController`) |
| `src/**/*.spec.ts` | 82 unit and component tests (Vitest, jsdom), 14 files |
| `e2e/routes.spec.js`, `e2e/transfers.spec.js` | 28 Chromium tests (14 × light and dark) against the mock |
| `e2e/stack/journey.spec.js` | One journey against the real Chapter 20 stack (`npm run test:stack`, not part of `npm test`) |
| `tools/` | Mock API (now with `POST /api/v1/transfers`, idempotency, balances, `POST /__mock/reset`), server (`--stack` proxies `/api` to the real API), source checks (now also token storage and the `Authorization` header) |
| `starter/src/` | The app with six faults (workspace project `finflow-web-starter`); spec files identical to the solution's. **Its checks are meant to fail.** |

## Tested versions (19 December 2026, Windows 11 only)

| Tool | Version |
|---|---|
| Node.js | 24.24.0, npm 11.21.3 |
| Angular | 22.3.4 (`@angular/cli` and `@angular/build` 22.3.2) |
| angular-auth-oidc-client | 22.0.3 (new in this chapter) |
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
npm test                          # source checks, 82 unit tests, production build, 28 Chromium tests
```

To use the app with the mock (simulated customer Asha), run the mock in one terminal and the dev server in another,
then open http://localhost:4200/transfers/new:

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
   realm allows for `finflow-web`), with `/api` passed to the API.

3. Stop the stack from Chapter 20's folder with `docker compose --profile app down -v` (`-v` also deletes its
   database volume).

To click through it yourself, keep the stack running and use `npm run start:stack` (the dev server with
`proxy.stack.conf.mjs`), then open http://localhost:4200 and sign in as `asha`.

Against the starter:

```powershell
npm run check:starter             # expected: 1 problem (parseFloat)
npm run test:unit:starter         # expected: 11 of 82 fail
```

## Expected results

- `✔ client identical to Chapter 23 (15 files); 33 app sources follow the rules`
- `Test Files  14 passed (14)`, `Tests  82 passed (82)`
- Build: `Initial total | 495.71 kB | 123.57 kB` (exact sizes vary slightly between builds); lazy chunks
  `admin-page` 461 bytes, `teller-page` 451 bytes
- `28 passed`
- `npm test` took about 99 s on the author's laptop (the Chromium tests run one at a time: the mock keeps balances
  in memory).
- `npm run test:stack`: `1 passed`, on the author's machine, with the stack on ports 18080 and 55432.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| After Keycloak sends you back: `Token Endpoint not defined` | The discovery metadata did not survive the redirect | Keep `authWellKnownEndPoints` in `SIGN_IN_IN_PROGRESS_KEYS` |
| Signed out after every reload | Tokens are in memory by design (ADR-026) | **Sign in** again; with Keycloak's session alive it needs no password |
| Keycloak says "Invalid parameter: redirect_uri" | The app was opened at another origin (127.0.0.1, another port) | Open http://localhost:4200 exactly |
| The stack test is signed out half-way | A full page load (`page.goto`) in the middle of the journey | Navigate through the app's links |
| "We don't know yet" on the first transfer after the stack starts | The API's 2-second risk check timed out and the API answered 503 | **Check again** (same key); the journey does this too |
| A server error disappears from its field | `setErrors()` is cleared when the form validates again | Server errors are validators bound to the value they judged (`transfer-page.ts`) |
| Unrelated unit tests time out on the first run after a change | Vitest's 5-second timeout during a cold compile | Run again |
| `ng test` prints failures you did not expect | With no project name it runs the starter too | Use the npm scripts, which name the project |

## Exercises

See section 26.10 of the chapter: (a) fix the starter; (b) pay someone new, with a payee lookup added to the API and
the client; (c) the form with signal forms, or a `BffAuth` through Chapter 17's BFF. Exercises (b) and (c) have no
reference solutions.
