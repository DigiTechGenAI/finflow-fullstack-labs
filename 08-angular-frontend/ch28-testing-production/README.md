# Lab 28 — Testing, Tooling and Production Readiness

Companion code for **Chapter 28** of *Java Full-Stack Engineering* (DigiTechGenAI). Fifth of five chapters towards
milestone **M8: FinFlow Angular UI**, which this lab completes.
Repository path: `08-angular-frontend/ch28-testing-production`

> **Educational simulation.** FinFlow is not banking software. No real money moves, and all names, accounts and
> amounts are fictional. The mock build talks to a small mock of the Chapter 20 API and uses a simulated sign-in; it
> is never shipped. The shipping build signs in at a local Keycloak with the realm's demo users, whose passwords are
> local test data. The web container runs plain HTTP on a developer laptop. Real banking front ends need an
> independent security review.

## Objective

One tested image for every environment, configured where it runs and never rebuilt for it. The simulated sign-in
kept out of that image, and the built files checked to prove it. The web server owns the security headers, caching
and its own error answers. Frontend/backend integration failures (scenario 10) tested three ways: the API down or
slow behind the web server, a deployment that removes an open page's code, and the recorded API answers drifting
from the real ones. Coverage with a measured floor, and an acceptance suite that runs the shipping image against
the real stack.

## What is here

| Path | Contents |
|---|---|
| `src/app/core/runtime-config.ts` | `/config.json` loaded once at start-up, every field checked, origins normalised; reading it before it has loaded is an error, not a default |
| `src/environments/environment.production.ts` | The shipping build: `provideAppInitializer` waits for the configuration; OIDC settings through `StsConfigHttpLoader` (`core/sign-in.ts`) |
| `src/environments/environment.ts`, `src/app/core/simulated-auth.ts` | The mock build (UI tests, `npm start`): the simulated sign-in, in a file only this environment imports |
| `src/app/core/updates.ts`, `src/app/pages/status-pages.ts` | Deployment skew: a lazy chunk that is gone reloads the page once (`withNavigationErrorHandler`); a second failure shows "FinFlow has been updated" |
| `src/app/core/gateway.ts`, `src/app/ui/load-failure.ts` | The web server's own 502/504 Problems: "FinFlow cannot be reached at the moment…" on account screens |
| `src/app/core/startup-failure.ts`, `src/main.ts` | A start-up failure (such as a bad `/config.json`) is explained on the page, built without an HTML sink |
| `Dockerfile`, `.dockerignore`, `web/` | The web image: `nginxinc/nginx-unprivileged:1.30.6-alpine`, pinned by digest, uid 101. `web/19-finflow.envsh` checks the settings; `web/templates/` are the nginx configuration and the ADR-027 headers; `web/21-finflow-verify.sh` refuses to start without them |
| `compose.yaml` | The web container on `127.0.0.1:4200`, read-only, no capabilities, `/api` passed to the Chapter 20 API on this machine |
| `tools/check-build.mjs` | The built files: no simulation, no source maps, no baked-in `config.json`; the mock build as the positive control |
| `tools/check-sources.mjs` | Rule 9: only the mock environment imports the simulated sign-in |
| `tools/serve.mjs` | Now serves only the mock build (`--root` for another folder); a missing file is a 404, as in nginx |
| `tools/slow-api.mjs` | A stand-in API that answers late, for the gateway-timeout test |
| `src/testing/eventually.ts` | `vi.waitFor` with a 5-second limit (its own is a fixed 1 second, too short with coverage on) |
| `src/**/*.spec.ts` | 120 unit and component tests (Vitest, jsdom), 17 files |
| `e2e/*.spec.js` | Chapters 25–27's 50 Chromium tests, now on the mock build |
| `e2e/skew/` | Deployment skew in Chromium: a newer deployment, and a broken one (no loop) |
| `e2e/container/` | The image: one image with two configurations, caching, headers, 502 and 504 Problems, a request never sent twice, a bad setting |
| `e2e/smoke/` | `@smoke` against the container and the real stack: the journey, an API outage during a transfer, the contract check; the renewal journey |
| `starter/src/` | The app with six faults (workspace project `finflow-web-starter`); spec files identical to the solution's. **Its checks are meant to fail.** |

## Tested versions (21 December 2026, Windows 11 only)

| Tool | Version |
|---|---|
| Node.js | 24.24.0, npm 11.21.3 |
| Angular | 22.3.4 (`@angular/cli` and `@angular/build` 22.3.2) |
| angular-auth-oidc-client | 22.0.3 |
| RxJS / TypeScript | 7.8.2 / 6.0.3 |
| Vitest / @vitest/coverage-v8 / jsdom | 5.1.2 / 5.1.2 / 31.3.0 |
| @playwright/test | 1.66.0 (Chromium 160.0.8195.19) |
| @axe-core/playwright | 4.14.1 |
| Web image | `nginxinc/nginx-unprivileged:1.30.6-alpine` (nginx 1.30.6, Alpine 3.24.2) |
| Docker | Docker Desktop on Windows (WSL 2), BuildKit |
| Stack (Chapter 20) | Keycloak 26.8.2, PostgreSQL 18.7, WireMock 3.13.2, `finflow-api:20.0.0` |

macOS and Linux have not been tested.

## Run it

```powershell
npm ci
npx playwright install chromium   # once, if Playwright's Chromium is not installed yet
npm test                          # rules, 120 unit tests with coverage, both builds, built-files check, 52 Chromium tests
```

The coverage report is in `coverage/finflow-web/index.html`; Playwright's in `playwright-report/`.

To use the app with the mock (simulated customer Asha), run the mock in one terminal and the dev server in another,
then open http://localhost:4200/accounts.

```powershell
npm run mock
```

```powershell
npm start
```

### The image

```powershell
npm run image                     # shipping build, built-files check, docker build -t finflow-web:28.0.0
npm run test:container            # starts and removes its own containers on ports 4290-4292; needs nothing else
```

### Against the real stack (local only)

1. Start Chapter 20's stack from its lab folder, with the jar built first (see that lab's README). If ports 8080 or
   5432 are taken on your machine, move them; the values below are the ones used for this README.

   ```powershell
   $env:FINFLOW_DB_PORT = '55432'; $env:FINFLOW_API_PORT = '18080'; $env:FINFLOW_MGMT_PORT = '18081'; docker compose --profile app up -d --build
   ```

2. In this folder, start the web container. It is published on **http://localhost:4200** (exactly: the only redirect
   URI the realm allows for `finflow-web`) and passes `/api` to the API's port on this machine:

   ```powershell
   $env:FINFLOW_API_PORT = '18080'; docker compose up -d
   ```

3. Run the `@smoke` journeys. They need the realm's demo password, read from the realm file. The outage journey
   stops and starts the API container `ch20-finflow-api-1` (set `FINFLOW_API_CONTAINER` if yours has another name):
   run it only on a stack you started yourself.

   ```powershell
   $env:FINFLOW_REALM_FILE = '<path to the Chapter 20 lab>/keycloak/finflow-realm.json'; npm run test:smoke
   ```

4. Optionally, with the same variable, the renewal journey (it waits 330 seconds on purpose):

   ```powershell
   npm run test:renewal
   ```

5. Stop the web container here with `docker compose down`, and the stack from Chapter 20's folder with
   `docker compose --profile app down -v` (`-v` also deletes its database volume).

Against the starter:

```powershell
npm run check:starter             # expected: 1 problem (the production environment imports the simulated sign-in)
npm run test:unit:starter         # expected: 6 of 120 fail
```

## Expected results

- `✔ client identical to Chapter 23 (15 files); 38 app sources and 2 environments follow the rules`
- `Test Files  17 passed (17)`, `Tests  120 passed (120)`; coverage of `src/app` about 91.8 % statements, 89.1 %
  branches, 87.0 % functions, 93.7 % lines; floors 88 / 85 / 83 / 90
- Shipping build: `Initial total | 452.33 kB | 112.13 kB`, lazy `transfer-page` 58.89 kB (sizes vary slightly between
  builds); budgets unchanged from Chapter 27, now 2.67 kB under the warning
- `✔ 6 built files in dist/finflow-web/browser: no simulation, no source maps, no baked-in configuration`
- `50 passed` (UI), `2 passed` (skew); `npm test` took 84–103 s on the author's laptop
- `npm run test:container`: `9 passed`
- `npm run test:smoke`: `4 passed`, on a fresh database and again on the warm stack (and see Troubleshooting);
  `npm run test:renewal`: `1 passed` (5.5 min, once)

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| The container exits at once; its log says `finflow: … is not set` or `… a character that is not allowed` | A required setting is missing, or a value could break out of the configuration | Set it; values may not contain quotes, spaces, `;`, `$`, `{`, `}` or `\` |
| The page says **FinFlow could not start** and names a setting | `/config.json` has a value the app refuses, such as an unknown time zone | Fix that environment variable and restart the container: no rebuild |
| Every other `/api` request is a 502 | An API host name with an address that does not work from the container (Docker Desktop gives `host.docker.internal` an IPv6 address) | Keep `proxy_next_upstream error` in `web/templates/default.conf.template` |
| After the API comes back, `/api` stays 502 for a few seconds | nginx marks an address that failed as down for 10 seconds | Wait; the outage journey polls for this |
| **Sign in** does nothing; the console shows `ERR_CONNECTION_RESET` for Keycloak's `.well-known` address | Keycloak could not be reached at that moment. Seen twice in ten stack runs on the author's machine, each time on the first sign-in of a run; cause not found, and not reproduced with `curl` | Wait a few seconds and run again. The app does not yet tell the customer (section 28.10) |
| The contract check's first transfer answers 503 on a stack that has just started | The API's 2-second risk check times out while WireMock is cold | Nothing to do: the check retries with the same Idempotency-Key, as the 503 asks |
| `npm test` stops with `does not meet global threshold` | Coverage fell below a floor | Find the tests that were removed, rather than lowering the floor |
| A unit test fails only with coverage on, after exactly 1 second | `vi.waitFor`'s fixed 1-second limit | Use `eventually()` from `src/testing/eventually.ts` |
| `ng test` prints failures you did not expect | With no project name it runs the starter too | Use the npm scripts, which name the project |

## Exercises

See section 28.11 of the chapter: (a) fix the starter; (b) a "staging" container against a second realm, proven with
the image ID; (c) the unit tests in real Chromium with Vitest's browser mode, compared with jsdom. Exercises (b)
and (c) have no reference solutions.
