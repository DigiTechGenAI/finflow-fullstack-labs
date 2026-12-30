# Lab 3 — DOM Events, Forms and Client-Side Validation

Companion code for **Chapter 3** of *Java Full-Stack Engineering* (DigiTechGenAI). Third step towards milestone
**M1: FinFlow Web UI prototype** (reached in Chapter 4).
Repository path: `01-web-foundations/ch03-dom-forms-validation`

> **Educational simulation.** FinFlow is not banking software. All names, account numbers and amounts are fictional.

## Objective

Make Chapter 2's transfer form interactive: validate with the API's own rules, show errors with Chapter 1's accessible
markup, map the API's Problem Details answers to fields, keep money as a string, and never insert text as markup.

## What is here

| Path | Contents |
|---|---|
| `tools/build-recorded.mjs` | Regenerates `solution/js/recorded-responses.js` from the two fixture files |
| `tools/serve.mjs` | A 46-line static server on `node:http` (GET/HEAD, 127.0.0.1 only). Browsers do not run ES modules from `file://` pages |
| `solution/js/validation.js` | Pure rules: amount pattern, minimum (BigInt), decimal places per currency, currency, accounts, reference length |
| `solution/js/problems.js` | Problem Details (RFC 9457) to field errors; never shows `detail` |
| `solution/js/render.js` | Error summary, inline errors and confirmation, built with `createElement` and `textContent` only |
| `solution/js/transfer-form.js` | Delegated `submit`, `change` and `click` listeners |
| `solution/js/fake-api.js` | Stand-in for `POST /api/v1/transfers`; Chapter 4 replaces it with `fetch` |
| `solution/js/recorded-responses.js` | Generated from `tests/fixtures/server-verdicts.json`; a test checks they are equal |
| `solution/*.html` | Lab 2's pages with `<meta>` CSP `default-src 'self'`; `transfer.html` loads the module |
| `starter/` | The same pages with `starter/js/starter.js`: inline `onclick`, `innerHTML`, `parseFloat`, alerts. **The tests are meant to fail here.** |
| `tests/fixtures/transfer-cases.json` | 25 transfer requests with the client's expected verdict |
| `tests/fixtures/server-verdicts.json` | The real Chapter 20 API's answers to those 25 requests, recorded on 17 December 2026 |
| `tests/unit/*.test.mjs` | `node:test`: the case table, agreement with the server, Problem Details mapping, a scan for number parsing (35 tests) |
| `tests/interaction.spec.js` | Delegation, ARIA-snapshot parity with `transfer-errors.html`, focus, server-only errors, markup as text, no-JS fallback (11) |
| `tests/csp.spec.js` | Policy present; injected inline script blocked; form works with the policy enforced (5) |
| `tests/` (Chapters 1 and 2) | As in Lab 2. `tokens.spec.js` now finds its folder from the project metadata instead of a `file://` URL |
| `playwright.config.js` | Two `webServer` entries (ports 4173 and 4174); projects `solution-light`, `solution-dark`, `starter` |

## Tested versions (17 December 2026)

| Tool | Version |
|---|---|
| Node.js | 24.24.0 (LTS) |
| @playwright/test | 1.66.0, with Chromium 160.0.8195.19 |
| @axe-core/playwright / axe-core | 4.14.1 / 4.14.1 |
| html-validate | 11.29.0 |
| Server verdicts | Chapter 20 application, JDK 21.0.12, its own Testcontainers test setup |

## Setup and verify

```
npm ci
npx playwright install chromium
npm test                 # html-validate, 35 unit tests, then 94 browser tests per theme: expected "188 passed"
npm run test:starter     # expected: 15 failed, 79 passed
npm run serve            # then open http://127.0.0.1:4173/transfer.html
```

Ports 4173 and 4174 must be free. `npm test` takes about 40 seconds; the starter run about 70 seconds.

## How the server verdicts were recorded

The 25 cases were sent through a scratch copy of the Chapter 20 lab by a temporary `@SpringBootTest` (MockMvc, the
lab's PostgreSQL Testcontainers and WireMock risk-stub configuration, a token for Asha, a fresh database per case).
The shipped Chapter 20 lab was not changed. To record them again after changing a rule on either side, do the same and
replace `server-verdicts.json`, then run `node tools/build-recorded.mjs` to regenerate `recorded-responses.js`.

## Manual checks

1. Run `npm run serve`, open the transfer page, and press **Send money** with the form empty. Focus moves to the error
   summary; the tab title starts with "Error:". Follow a summary link with the keyboard: focus lands in the field.
2. Fix one field and leave it (Tab). Its error disappears without focus moving.
3. With a screen reader, repeat steps 1 and 2. The author did not do this for this edition.

## Deliberate failure exercises

1. In `render.js`, replace `el.textContent = text` with `el.innerHTML = text`. Which tests fail, and what happens with
   the CSP turned off?
2. In `validation.js`, replace the BigInt comparison with `parseFloat(amount) < 0.01`. Which test fails, and why?
3. Remove `.trim()` from `validateTransfer`. Which case now disagrees with the client table, and what does the server
   say about it?
4. In `problems.js`, delete the `invalid-amount` entry. What does the user see for `25.001` if it reaches the server?

## Troubleshooting

- **Nothing happens when I submit, and the page was opened from disk.** Modules do not run from `file://`; use
  `npm run serve`.
- **`EADDRINUSE` when the tests start.** Another program uses port 4173 or 4174; stop it, or change both ports in
  `playwright.config.js`.
- **"Unexpected dialog" in a test.** Something called `alert()`; the tests treat any dialog as a failure.
- **`recorded-responses.js is exactly the recorded server verdicts` fails.** The fixture changed; run
  `node tools/build-recorded.mjs`.
