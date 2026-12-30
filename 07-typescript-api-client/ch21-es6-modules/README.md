# Lab 21 — ES6+ Foundations, Functional Operations and Modules

Companion code for **Chapter 21** of *Java Full-Stack Engineering* (DigiTechGenAI). First of three steps towards
milestone **M7: FinFlow Typed API Client** (reached in Chapter 23).
Repository path: `07-typescript-api-client/ch21-es6-modules`

> **Educational simulation.** FinFlow is not banking software. This package moves no money and talks to no server.
> All names, accounts and amounts are fictional.

## Objective

Build `@finflow/client`, the data layer of FinFlow's browser client, as plain ES modules with no build step:
exact money, frozen values, pure statement functions, time-zone-aware days and one public API that the runtime
enforces. Run the same files in Node and in Chromium.

## What is here

| Path | Contents |
|---|---|
| `package.json` | The package `@finflow/client`. `"exports"` names only `index.js`; the custom condition `finflow-starter` points the same name at `starter/src/` |
| `src/index.js` | The public API: re-exports only (29 names) |
| `src/money.js` | `money("97.50", "USD")` → frozen `{ minor: 9750n, currency }`; add, subtract, compare, sum, `toDecimalString`, `format` (Intl, given the decimal string) |
| `src/accounts.js` | Accounts from the API with Money balances; active accounts; totals per currency |
| `src/statements.js` | Pages and cursors, `newestFirst`, `withRunningBalance`, `totals`, `dayOf(iso, timeZone)`, `byDay` |
| `src/transfers.js` | The transfer policy and `checkLimit`; the request body for `POST /api/v1/transfers`; a created transfer |
| `src/problems.js` | Problem Details as values; field errors grouped and sorted |
| `src/freeze.js` | `deepFreeze` (internal: not exported) |
| `starter/src/` | The same package with five faults: float sums, `sort` in place, a shared mutable default, local-time days, an import cycle. **The tests are meant to fail here.** |
| `tests/unit/` | `node:test`, importing the package by name (40 tests) |
| `tests/browser/` | A statement page that loads the package through an import map, and `client.spec.js` (4 tests) |
| `tests/fixtures/` | Responses and transfer verdicts recorded from the Chapter 20 API on 18 December 2026 (copied from Lab 4); `cycle/` is a two-file import cycle for one test |
| `tools/serve.mjs` | A static file server for the browser tests (`node:http`, 127.0.0.1 only) |

## Tested versions (18 December 2026, Windows 11 only)

| Tool | Version |
|---|---|
| Node.js | 24.24.0 (`engines`: `>=24.8.0`) |
| npm | 11.21.3 |
| @playwright/test | 1.66.0 (Chromium 160.0.8195.19) |

No other dependencies. macOS and Linux have not been tested.

## Run it

```powershell
npm ci
npx playwright install chromium   # once, if Playwright's Chromium is not installed yet
npm test                          # 40 unit tests, then 4 browser tests
```

Against the starter:

```powershell
npm run test:unit:starter         # expected: 8 of 40 fail
npm run test:browser:starter      # expected: 2 of 4 fail
```

To look at the page yourself: `node tools/serve.mjs 4175`, then open
`http://127.0.0.1:4175/tests/browser/statement.html?tz=America/New_York` (add `&impl=starter` for the starter).

## Expected results

- Solution: 40/40 unit tests in about 0.3 s, 4/4 browser tests in about 3 s.
- Starter: 8 unit tests fail (sums at full precision ×2, format leak, newest-first, running balance, two day tests,
  import cycle) and 2 browser tests fail (the page stops on `sort` of a frozen array; days in the browser's zone).

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `node --test tests/unit/` runs nothing and reports one failure | Node 24 treated the folder as one file | Use the npm script, which passes the glob `"tests/unit/*.test.mjs"` |
| `ERR_PACKAGE_PATH_NOT_EXPORTED` | Importing a file inside the package | Import `'@finflow/client'` only; that is the point of `"exports"` |
| `TZ=...` has no effect on the day tests | Node on Windows ignored `TZ` in our runs | The tests do not depend on it; pass a zone to `dayOf` |
| Browser tests cannot start the server | Port 4175 in use | Stop the other process or change the port in `playwright.config.js` |
| Browser page blank, `Failed to resolve module specifier` | Page opened from disk or without the import map | Serve over HTTP with `tools/serve.mjs` |

## Exercises

See section 21.10 of the chapter: (a) fix the starter; (b) a CSV export with RFC 4180 quoting and a guard against
formula injection; (c) a lazy pipeline with iterator helpers, measured on your machine. Exercises (b) and (c) have
no reference solutions.
