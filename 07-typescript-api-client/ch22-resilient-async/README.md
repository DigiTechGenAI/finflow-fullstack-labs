# Lab 22 — Resilient Asynchronous JavaScript and Debugging

Companion code for **Chapter 22** of *Java Full-Stack Engineering* (DigiTechGenAI). Second of three steps towards
milestone **M7: FinFlow Typed API Client** (reached in Chapter 23).
Repository path: `07-typescript-api-client/ch22-resilient-async`

> **Educational simulation.** FinFlow is not banking software. The lab's server is a test stand-in that answers like
> the Chapter 20 API; no money moves. All names, accounts and amounts are fictional.

## Objective

Give `@finflow/client` (Lab 21) a network layer: timeouts and cancellation reported as different outcomes, retries
only where repeating is safe (reads, and transfers with their own `Idempotency-Key`), `Retry-After`, jittered
backoff and a deadline; "latest wins" and "one at a time" for screens. Prove it against a server that fails on purpose.

## What is here

| Path | Contents |
|---|---|
| `src/http.js` | `request()` (internal): one exchange; never throws; `ok`, `problem`, `http`, `bad-response`, `timeout`, `network`, `cancelled` |
| `src/retry.js` | `DEFAULT_RETRY`, `isTransient`, `delayBefore` (Retry-After or full jitter), `withRetry` (attempts, deadline, cancellable waits, `onAttempt`) |
| `src/api.js` | `createClient({ baseUrl, ... })`: `getAccounts`, `getStatementPage`, `getTransferPolicy`, `postTransfer(body, key)` |
| `src/control.js` | `createLatest` (latest wins), `exclusive` (one at a time) |
| `src/` (other files) | Lab 21's package, unchanged |
| `starter/src/` | The same package with six faults: a new key per retry, retrying every failure, no Retry-After or jitter, a `Promise.race` timeout, no cancellation, a dropped promise chain. **The tests are meant to fail here.** |
| `tests/support/fault-server.mjs` | A `node:http` stand-in for the API: delays, hangs, dropped connections, half bodies, recorded problems; keeps transfers by key; logs every request |
| `tests/unit/` | `node:test` (77 tests: Lab 21's 40 + http 10, retry 12, api 11, control 4) |
| `tests/browser/` | Lab 21's statement page, and `transfers.html` with `async.spec.js` (3 tests: account switching, double click, lost answer) |
| `tests/fixtures/` | Responses recorded from the Chapter 20 API on 18 December 2026 (from Lab 4) |
| `tools/serve.mjs` | Static file server for the browser tests (127.0.0.1 only) |

## Tested versions (19 December 2026, Windows 11 only)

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
npm test                          # 77 unit tests, then 7 browser tests
```

Against the starter:

```powershell
npm run test:unit:starter         # expected: 18 fail, 1 stopped by the 10 s test timeout
npm run test:browser:starter      # expected: 2 of 7 fail
```

## Expected results

- Solution: 77/77 unit tests in about 2–3 s; 7/7 browser tests.
- Starter: the unit run takes about 15 s because one test (a response body cut off half way) waits for the test
  timeout; see the chapter, section 22.6.2.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| A unit test run never finishes | A request with no real timeout, as in the starter | Keep `--test-timeout` in the npm scripts; fix the timeout with `AbortSignal` |
| `withRetry needs repeatable: true or false` | A call that did not say whether it is safe to repeat | Decide, and pass it |
| `postTransfer needs the transfer's Idempotency-Key` | No key, or not a UUID | Create one with `crypto.randomUUID()` when the user confirms; reuse it until the outcome is known |
| Tests print "generated asynchronous activity after the test ended" | A promise chain nobody awaits | Return or await the chain |
| Browser tests cannot start | Port 4176 in use | Stop the other process or change the port in `playwright.config.js` |

## Exercises

See section 22.10 of the chapter: (a) fix the starter; (b) a retry budget with a cool-down; (c) single-flight reads.
Exercises (b) and (c) have no reference solutions.
