# Lab 1 — Semantic HTML, Document Architecture and Accessibility

Companion code for **Chapter 1** of *Java Full-Stack Engineering* (DigiTechGenAI). First step towards milestone
**M1: FinFlow Web UI prototype** (reached in Chapter 4).
Repository path: `01-web-foundations/ch01-semantic-accessible-ui`

> **Educational simulation.** FinFlow is not banking software. All names, account numbers and amounts are fictional.
> Passing these tests does not make a page "accessible" in any legal sense.

## Objective

Build FinFlow's dashboard and "Send money" form in plain HTML so that they work with a keyboard and assistive
technology, and prove it with automated tests in a real browser plus a manual check.

## What is here

| Path | Contents |
|---|---|
| `solution/index.html` | Dashboard: landmarks, skip link, Asha's two accounts, recent activity as a data table |
| `solution/transfer.html` | Send money form: fieldset for the source account, labelled controls, hints, API field names |
| `solution/transfer-errors.html` | The same form as the API's `400` would leave it: error summary, inline errors, `aria-invalid` |
| `solution/base.css` | Only what accessibility needs: visible focus, errors not by colour alone, 24×24 px targets |
| `starter/` | The same pages written the hurried way. **The tests are meant to fail here.** |
| `tests/axe.spec.js` | axe-core: WCAG 2.0/2.1/2.2 A and AA plus best practice, each page (3 tests) |
| `tests/structure.spec.js` | `lang`, title, headings, landmarks, skip link, current page (15) |
| `tests/form.spec.js` | Labels, group, amount as text, hints, API limits, error summary and states (11) |
| `tests/table.spec.js` | Caption, headers, debit/credit in words, currencies (4) |
| `tests/keyboard.spec.js` | Tab order, no positive `tabindex`, no click handlers on non-interactive elements, visible focus (11) |
| `playwright.config.js` | Two projects, `solution` and `starter`, running the same tests |
| `.htmlvalidate.json` | `recommended` + `document` presets; SRI only for cross-origin files |

## Tested versions (17 December 2026)

| Tool | Version |
|---|---|
| Node.js | 24.24.0 (LTS). html-validate needs `^22.22.0 \|\| >=24.8.0`, @axe-core/playwright `>=22.12.0` |
| @playwright/test | 1.66.0, with Chromium 160.0.8195.19 |
| @axe-core/playwright / axe-core | 4.14.1 / 4.14.1 |
| html-validate | 11.29.0 |

Node.js 18 and 20 are end of life and too old for these tools.

## Setup

```
npm ci
npx playwright install chromium
```

`npx playwright install chromium` downloads Playwright's own Chromium build (about 1 GB on disk with the headless
shell) into your user profile.

## Verify

```
npm test                 # html-validate on solution/, then the 44 browser tests on solution/
npm run validate:starter # expected: 18 errors
npm run test:starter     # expected: 42 failed, 2 passed
```

Expected for `npm test`: `44 passed` (about 8 seconds). The starter run takes about a minute, because each failing
check waits up to 2 seconds for an element that is not there.

The two starter tests that pass are correct to pass: its dashboard has no positive `tabindex`, and it already uses
the API field names.

## Manual checks

1. Open `solution/transfer-errors.html`. Press Tab: the skip link appears with a visible outline. Press Enter: focus
   moves to the main content. Tab to the first error link and press Enter: focus moves to the "To" field.
2. Open your browser's developer tools, Accessibility panel, and select the Amount field. Its name is "Amount", its
   description is the hint followed by the error, and it is marked invalid.
3. With a screen reader (NVDA or Narrator on Windows, VoiceOver on macOS), work through the checklist in Chapter 1,
   section 1.6.3. The author did not do this step for this edition.

## Deliberate failure exercises

1. In `solution/base.css`, delete the target-size rule. Which axe rule fails, and on which elements?
2. Replace the "Send money" `<button>` with `<div onclick="this.closest('form').submit()">Send money</div>`.
   Which tests fail? Does axe?
3. Remove `aria-describedby` from the amount field in `transfer-errors.html`. Which test notices?
4. In `.htmlvalidate.json`, remove `html-validate:document` and run `npm run validate:starter`. Which errors disappear?

## Troubleshooting

- **`Unsupported engine` or a syntax error when running html-validate.** Node.js is too old. Use 24.8 or newer.
- **`browserType.launch: Executable doesn't exist`.** Run `npx playwright install chromium`.
- **axe reports `target-size` on your own changes.** A link or control outside a sentence is under 24×24 CSS
  pixels. See WCAG 2.2 success criterion 2.5.8 and its exceptions.
- **html-validate does not report a missing label.** Check that `html-validate:document` is in `extends`;
  `npx html-validate --print-config solution/transfer.html` shows the rules in effect.
- **`require-sri` errors on your own stylesheet.** Keep `"target": "crossorigin"`; SRI is for files from other origins.

## Extension challenge

Add a "Saved payees" section to the dashboard in which every "Send money" link names its payee, and a test that every
link on the page has a unique accessible name. See Chapter 1, exercise (b).
