# Lab 4 — Async JavaScript, Browser Storage and Frontend Workflow

Companion code for **Chapter 4** of *Java Full-Stack Engineering* (DigiTechGenAI). Reaches milestone
**M1: FinFlow Web UI prototype**.
Repository path: `01-web-foundations/ch04-async-storage-workflow`

> **Educational simulation.** FinFlow is not banking software. The lab's API is a mock that answers like the real
> Chapter 20 API but moves no money and ignores authentication. All names, accounts and amounts are fictional.

## Objective

Load the dashboard with `fetch` and handle every outcome; send transfers with an idempotency key that survives a lost
answer; keep nothing but the theme preference in browser storage; profile a slow render.

## What is here

| Path | Contents |
|---|---|
| `tools/serve.mjs` | Static files plus the mock API on the same origin (`node:http`, 127.0.0.1 only) |
| `tools/mock-api.mjs` | `GET /api/v1/accounts`, `…/accounts/{id}/transactions?cursor&size`, `/transfer-policy`, `POST /api/v1/transfers` (idempotency keys kept in memory). `/api/v1/__mock/transfers?key=` is test support only |
| `tools/profile.mjs` | `npm run profile [-- rows]`: Chromium traces of the starter and solution rendering 500 rows, written to `profile/` |
| `solution/js/api.js` | `request()`: never throws; returns `ok`, `problem`, `http`, `bad-response`, `timeout` or `network`; 10 s timeout |
| `solution/js/messages.js` | What the user reads for each failure; never the API's `detail` |
| `solution/js/dashboard.js` | Accounts and recent transfers with loading, empty and failed states; Show more transfers |
| `solution/js/transfer-form.js` | Chapter 3's form, sending with `fetch`; one `Idempotency-Key` per attempt |
| `solution/js/theme-init.js`, `theme.js` | The theme preference: applied before first paint (classic script), chosen in the footer |
| `solution/dashboard-reference.html` | The loaded dashboard, written by hand; `dashboard.spec.js` compares the live page with it |
| `starter/` | `.then(r => r.json())` without checks, an endless spinner, `Number(...).toFixed(2)`, a new key per click, the last transfer in `localStorage`, `innerHTML +=` with a layout read per row. **The tests are meant to fail here.** |
| `tests/fixtures/chapter20-responses.json` | Real Chapter 20 responses (status, headers, body), recorded 18 December 2026 |
| `tests/fixtures/mock-data.json` | The mock's data: fictional, in the recorded shapes |
| `tests/unit/` | `node:test`: Chapter 3's rules, `request()` against a real HTTP server, fixture shapes (47 tests) |
| `tests/dashboard.spec.js` | Parity with the reference page, every state, Show more (12) |
| `tests/transfer-api.spec.js` | Idempotency keys after double clicks, lost answers, `503`, `422`, edits, replays (6) |
| `tests/storage.spec.js` | Only `finflow.theme` stored; theme before first paint; tabs; storage blocked (6) |
| `tests/integration.spec.js` | Cross-origin calls blocked by CSP and by CORS; a refused connection (3) |
| `tests/` (Chapters 1–3) | As in Lab 3, but loading pages through `gotoReady()`; `table.spec.js` and `layout.spec.js` updated for the API's data (see the chapter, section 4.6.1) |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| Node.js | 24.24.0 (LTS) |
| @playwright/test | 1.66.0, with Chromium 160.0.8195.19 |
| @axe-core/playwright / axe-core | 4.14.1 / 4.14.1 |
| html-validate | 11.29.0 |
| Recorded API | Chapter 20 application, JDK 21.0.12, its own Testcontainers test setup |

## Setup and verify

```
npm ci
npx playwright install chromium
npm test                 # html-validate, 47 unit tests, then 121 browser tests per theme: expected "242 passed"
npm run test:starter     # expected: 44 failed, 77 passed
npm run serve            # then open http://127.0.0.1:4173/
npm run profile          # optional: two traces in profile/ and a table of timings
```

Ports 4173 and 4174 must be free. `npm test` takes about a minute (one test waits for the 10-second timeout).

## Manual checks

1. `npm run serve`, open the dashboard, Tab to **Show more transfers** and press Enter. Two rows are added, the
   status says "That is all of them", and focus moves to the table.
2. Choose **Dark** in the footer and reload: the page never shows the light theme first. DevTools > Application >
   Local storage holds only `finflow.theme`.
3. Load the dashboard, then set DevTools > Network to Offline and press **Show more transfers**: the status says
   FinFlow could not be reached, and the button stays for another try. (Reloading while offline would not load
   the page itself.)
4. Open `profile/starter-trace.json` in DevTools > Performance > Load profile and find the repeated Layout events.
5. With a screen reader, listen to steps 1 and 3. The author did not do this for this edition.

## Deliberate failure exercises

1. In `transfer-form.js`, create the key on every submit (`pending = { key: crypto.randomUUID(), … }` always).
   Which tests fail?
2. In `api.js`, remove the `try`/`catch` around `response.json()`. Which unit and browser tests fail, and what does
   the dashboard show when the API returns broken JSON?
3. Load `theme-init.js` with `type="module"`. Which test fails, and what do you see on reload?
4. Add `sessionStorage.setItem('draft', amount)` to the form. Which test fails?

## Troubleshooting

- **The dashboard says "Loading…" forever when opened from disk.** Modules and `fetch` need `npm run serve`.
- **`EADDRINUSE`.** Another program uses port 4173 or 4174.
- **The timeout test takes 10 seconds.** That is the timeout being tested.
- **`fixtures.test.mjs` fails after editing `mock-data.json`.** A field's name or type no longer matches the recorded
  API response.
