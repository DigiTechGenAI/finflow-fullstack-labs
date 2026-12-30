# Lab 25 — Change Detection, Signals, Routing and State Management

Companion code for **Chapter 25** of *Java Full-Stack Engineering* (DigiTechGenAI). Second of five chapters towards
milestone **M8: FinFlow Angular UI**.
Repository path: `08-angular-frontend/ch25-signals-routing-state`

> **Educational simulation.** FinFlow is not banking software. The browser talks to a small mock of the Chapter 20
> API that serves fixed, recorded answers and ignores authentication. The signed-in customer is a configured value
> until Chapter 26 adds real sign-in. No money moves. All names, accounts and amounts are fictional.

## Objective

Chapter 24's screen becomes an application with addresses: `/accounts/:accountId` survives reload and Back. A
resolver turns the address into an `Account`; `canMatch` guards keep customers out of the (lazy) teller and admin
areas; a 401 from the API ends the session. The statement loads with `resource()`, the filter resets with
`linkedSignal`, and every navigation sets a title and moves focus to the new heading.

## What is here

| Path | Contents |
|---|---|
| `src/app/app.routes.ts` | All routes, guards, resolvers, titles and the two lazy pages |
| `src/app/core/` | `session.ts` (`SESSION`, `SessionStore`, `endsSession`), `guards.ts` (`requireRole`, `showInstead`), `navigation.ts` (`FinflowTitleStrategy`, `NavigationFocus`), `accounts.store.ts`, `finflow.ts`, `load-state.ts` |
| `src/app/accounts/` | `accounts-page.ts` (layout with a nested outlet), `accounts-home.ts`, `account-activity.ts`, `account.resolvers.ts`, `statement.store.ts` (`resource()`) |
| `src/app/ui/` | Presentational components (now including `direction-filter`) and the `money` pipe. They inject nothing |
| `src/app/pages/` | Status pages (signed out, forbidden, not found, transfers placeholder) and the lazy `teller-page`, `admin-page` |
| `src/libs/finflow-client/` | Chapter 23's client, byte for byte (SHA-256 checked) |
| `src/testing/fakes.ts` | A fake client from recorded Chapter 20 responses (including a real 401), sessions for each role, the app's providers |
| `src/**/*.spec.ts` | 43 unit and component tests (Vitest, jsdom) |
| `e2e/routes.spec.js` | 18 Chromium tests (9 × light and dark): axe on 5 pages, deep link + reload, Back/Forward, keyboard and focus, skip link, no lazy teller/admin code for customers |
| `tools/` | Mock API and server, source checks (now also: no `.snapshot`, no navigation in `ui/`) |
| `starter/src/` | The app with six faults (workspace project `finflow-web-starter`); spec files identical to the solution's. **Its checks are meant to fail.** |

## Tested versions (19 December 2026, Windows 11 only)

| Tool | Version |
|---|---|
| Node.js | 24.24.0, npm 11.21.3 (`engines`: `^22.22.3 \|\| ^24.15.0 \|\| >=26.0.0`) |
| Angular | 22.3.4 (`@angular/cli` and `@angular/build` 22.3.2) |
| TypeScript | 6.0.3 (7.1.2 exists; Angular 22 requires `>=6.0 <6.1`) |
| Vitest / jsdom | 5.1.2 / 31.3.0 |
| @playwright/test | 1.66.0 (Chromium 160.0.8195.19); 1.66.1 exists and was not adopted |
| @axe-core/playwright | 4.14.1 (axe-core 4.14.1) |

macOS and Linux have not been tested.

## Run it

```powershell
npm ci
npx playwright install chromium   # once, if Playwright's Chromium is not installed yet
npm test                          # source checks, 43 unit tests, production build, 18 Chromium tests
```

To use the app, run the mock API in one terminal and the dev server in another, then open
http://localhost:4200/accounts/aaaaaaaa-0000-4000-8000-000000000001:

```powershell
npm run mock
```

```powershell
npm start
```

Against the starter:

```powershell
npm run check:starter             # expected: 1 problem (route snapshot)
npm run test:unit:starter         # expected: 10 of 43 fail
```

## Expected results

- `✔ client identical to Chapter 23 (15 files); 23 app sources follow the rules`
- `Test Files  9 passed (9)`, `Tests  43 passed (43)`
- Build: `Initial total | 276.85 kB | 76.97 kB`; lazy chunks `admin-page` 461 bytes, `teller-page` 451 bytes
- `18 passed`
- `npm test` took about 32 s on the author's laptop.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| A test of Back never sees the earlier page | The router listens for history changes only after `initialNavigation()` | Start tests with `Location.go(url)` and `router.initialNavigation()` (see `app.spec.ts`) |
| `router.url` and the address bar differ | A redirect with `browserUrl` (or `skipLocationChange`) | Assert on `Location.path()` for what the user sees |
| `NG0203` / "inject() must be called from an injection context" in a resolver | `inject()` after an `await` | Inject everything before the first `await` |
| `Type '"true"' is not assignable to ...` on `ariaCurrentWhenActive` | Strict templates: the input is a boolean or a token | Bind it: `[ariaCurrentWhenActive]="true"` |
| `Unexpected routed component type` from `RouterTestingHarness` | The harness checks the top-level routed component | Query the child with `By.directive(...)` |
| The page shows "We could not reach FinFlow" | The mock API is not running | `npm run mock` before `npm start` |
| `ng test` prints failures you did not expect | With no project name it runs the starter too | Use the npm scripts, which name the project |

The `NG0203` row: the code is Angular's `MISSING_INJECTION_CONTEXT` (203); the lab's code avoids the error, and it was not reproduced for this README.

## Exercises

See section 25.10 of the chapter: (a) fix the starter; (b) a teller's deep link, with the client operation added in
its own package; (c) a `CanDeactivateFn` for unsaved changes, and `AccountsStore` on `resource()`. Exercises (b) and
(c) have no reference solutions.
