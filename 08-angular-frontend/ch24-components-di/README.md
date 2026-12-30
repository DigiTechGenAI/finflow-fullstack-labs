# Lab 24 — Angular Components, Templates, Dependency Injection and Business Services

Companion code for **Chapter 24** of *Java Full-Stack Engineering* (DigiTechGenAI). First of five chapters towards
milestone **M8: FinFlow Angular UI**.
Repository path: `08-angular-frontend/ch24-components-di`

> **Educational simulation.** FinFlow is not banking software. The browser talks to a small mock of the Chapter 20
> API that serves fixed, recorded answers and ignores authentication (sign-in is Chapter 26). No money moves. All
> names, accounts and amounts are fictional.

## Objective

FinFlow's first Angular screen: the Part I shell (skip link, header, navigation, main, footer), an accounts overview
with totals per currency, and the selected account's recent activity. Components get data from stores (Angular
services); only stores call the Chapter 23 client, which is injected through an `InjectionToken` and replaced by a
fake in tests.

## What is here

| Path | Contents |
|---|---|
| `src/app/core/` | `finflow.ts` (`FINFLOW_CONFIG`, `FINFLOW_CLIENT`, `provideFinflow`), `accounts.store.ts` (root store), `load-state.ts` |
| `src/app/accounts/` | Containers `accounts-page.ts` and `statement-panel.ts`; `statement.store.ts` (one per panel, aborted on destroy) |
| `src/app/ui/` | Presentational components (`account-list`, `currency-totals`, `statement-table`, `load-failure`) and the `money` pipe. They inject nothing |
| `src/app/app.ts`, `app.html` | The shell |
| `src/libs/finflow-client/` | Chapter 23's client, copied byte for byte (checked by SHA-256 against `tools/finflow-client.sha256.json`) |
| `src/styles/` | Chapters 2–4's stylesheets, unchanged |
| `src/testing/fakes.ts` | A fake client answering from `tests/fixtures/` (responses recorded from the Chapter 20 API) |
| `src/**/*.spec.ts` | 36 unit and component tests (Vitest, jsdom) |
| `e2e/shell.spec.js` | 6 Chromium tests (axe, light and dark; keyboard; skip link) on the production build |
| `tools/mock-api.mjs`, `tools/serve.mjs` | The mock API, and a server for it plus `dist/` (127.0.0.1 only) |
| `tools/check-sources.mjs` | Client identity; no `inject(` in `ui/`; no `parseFloat(`/`Number(`; `createClient(` only in `core/finflow.ts` |
| `starter/src/` | The app with six faults (a second workspace project, `finflow-web-starter`). Its spec files are identical to the solution's. **Its checks are meant to fail.** |
| `.browserslistrc` | Narrowed browser targets (Chrome/Edge 128, Firefox 134, Safari/iOS 18.2); see the chapter, section 24.5.1 |

## Tested versions (19 December 2026, Windows 11 only)

| Tool | Version |
|---|---|
| Node.js | 24.24.0, npm 11.21.3 (`engines`: `^22.22.3 \|\| ^24.15.0 \|\| >=26.0.0`; Node.js 18 is refused) |
| Angular | 22.3.4 (`@angular/cli` and `@angular/build` 22.3.2) |
| TypeScript | 6.0.3 |
| Vitest / jsdom | 5.1.2 / 31.3.0 |
| @playwright/test | 1.66.0 (Chromium 160.0.8195.19) |
| @axe-core/playwright | 4.14.1 (axe-core 4.14.1) |

macOS and Linux have not been tested.

## Run it

```powershell
npm ci
npx playwright install chromium   # once, if Playwright's Chromium is not installed yet
npm test                          # source checks, 36 unit tests, production build, 6 Chromium tests
```

To use the app, start the mock API in one terminal and the dev server in another, then open http://localhost:4200/:

```powershell
npm run mock
```

```powershell
npm start
```

Against the starter:

```powershell
npm run check:starter             # expected: 3 problems
npm run test:unit:starter         # expected: 17 of 36 fail
```

npm 11 reports that it did not run the install scripts of `@parcel/watcher`, `esbuild`, `lmdb` and
`msgpackr-extract`. Everything above works without them; the lab does not approve them.

## Expected results

- `✔ client identical to Chapter 23 (15 files); 13 app sources follow the rules`
- `Test Files  9 passed (9)`, `Tests  36 passed (36)`
- Build: `Initial total | 144.85 kB | 43.19 kB` (raw, estimated transfer), no budget warnings
- `6 passed`
- `npm test` took about 19 s on the author's laptop.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| Under Node.js 18 the CLI exits with a message about the Node.js version | Angular CLI 22 needs Node.js 22.22.3+, 24.15.0+ or 26+ | Install Node.js 24 LTS |
| `ng test` prints failures you did not expect | With no project name it runs the starter too | Use `npm run test:unit` (it names `finflow-web`) |
| The page shows "We could not reach FinFlow" | The mock API is not running | `npm run mock` before `npm start` |
| `Run npm run build first` from `tools/serve.mjs` | No production build in `dist/` | `npm run build`, or use `npm start` for development |
| Browser tests cannot start | Port 4181 in use | Stop the other process or change the port in `playwright.config.js` |
| `src/libs/finflow-client/... differs from Chapter 23's copy` | The copied client was edited | Change the client in its own package (Chapter 23), not here |
| `TS2322: Type '"..."' is not assignable to type 'never'` in a template | A `@switch` with `@default never;` misses a state | Add the missing `@case` |

## Exercises

See section 24.10 of the chapter: (a) fix the starter; (b) white-label branding through an `InjectionToken`;
(c) configuration from `/config.json` with `provideAppInitializer`. Exercises (b) and (c) have no reference solutions.
