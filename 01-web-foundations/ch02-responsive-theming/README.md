# Lab 2 — Responsive Layout, CSS Architecture and Theming

Companion code for **Chapter 2** of *Java Full-Stack Engineering* (DigiTechGenAI). Second step towards milestone
**M1: FinFlow Web UI prototype** (reached in Chapter 4).
Repository path: `01-web-foundations/ch02-responsive-theming`

> **Educational simulation.** FinFlow is not banking software. All names, account numbers and amounts are fictional.

## Objective

Style Chapter 1's pages with design tokens, a light and a dark theme, and a mobile-first layout, without breaking any
Chapter 1 test.

## What is here

| Path | Contents |
|---|---|
| `solution/tokens.css` | Layer order; primitive and semantic tokens; `color-scheme: light dark` and `light-dark()` |
| `solution/base.css` | Element defaults, focus outline, 24 px minimum targets, `accent-color` |
| `solution/layout.css` | Page width, header, navigation, dashboard grid (with the `min-inline-size: 0` fix), account list |
| `solution/components.css` | Account card (container query), table scroll region, form, errors, button, footer |
| `solution/*.html` | Chapter 1's pages with four stylesheet links, a dashboard wrapper, card wrappers and the table region |
| `starter/` | The same HTML with one hurried `starter.css`. **The tests are meant to fail here.** |
| `tests/` (Chapter 1) | `axe`, `structure`, `form`, `table`, `keyboard` specs and `pages.js`, byte-for-byte as in Lab 1 |
| `tests/tokens.spec.js` | No literal colours outside `tokens.css`; contrast of every token pair (2 tests) |
| `tests/layout.spec.js` | Reflow at 320/768/1280 px, axe at 320 px, table region, dashboard, card, form layout (20) |
| `tests/resilience.spec.js` | WCAG 1.4.12 text spacing, 200% text, forced colours (12) |
| `tests/contrast.js` | The WCAG 2.x contrast-ratio formula |
| `playwright.config.js` | Projects `solution-light`, `solution-dark`, `starter` |

## Tested versions (17 December 2026)

| Tool | Version |
|---|---|
| Node.js | 24.24.0 (LTS) |
| @playwright/test | 1.66.0, with Chromium 160.0.8195.19 |
| @axe-core/playwright / axe-core | 4.14.1 / 4.14.1 |
| html-validate | 11.29.0 |

## Setup and verify

```
npm ci
npx playwright install chromium
npm test                 # html-validate, then 78 tests in light + 78 in dark: expected "156 passed"
npm run test:starter     # expected: 35 failed, 43 passed
```

`npm test` takes about 25 seconds; the starter run about 35 seconds.

## Manual checks

1. Open `solution/index.html` and switch your system between light and dark mode. Every colour should change, and
   text should stay readable.
2. Use device emulation at 320 px wide: nothing scrolls sideways except the activity table, inside its own region.
   Tab to the region and use the arrow keys to scroll it.
3. In Windows, turn on a contrast theme (Settings, Accessibility, Contrast themes) and open the pages. Focus and the
   "Send money" button must stay visible. Playwright's forced-colours emulation does not repaint the page, so this
   step can only be done by hand. The author did not do it for this edition.

## Deliberate failure exercises

1. Delete `.dashboard > * { min-inline-size: 0; }` from `layout.css`. Which tests fail, and at which widths?
2. Change the container query in `components.css` to `21rem`. Which test fails, and why does the card's padding matter?
3. Write `color: #1d4ed8;` into `components.css`. Which test fails?
4. Change `--blue-300` in `tokens.css` to `#1e3a8a`. Which theme fails the contrast test, and on which pairs?
5. Replace the `<section class="table-scroll" …>` with `<div class="table-scroll" tabindex="0" role="region" …>` and
   run `npm run validate`.

## Troubleshooting

- **The page scrolls sideways only on a phone.** A wide child in a grid or flex item: add `min-inline-size: 0` to the
  item. Find the element with the browser's grid overlay or by comparing `scrollWidth` with the window width.
- **A container query never matches.** The container is measured by its content box, without padding; and the
  element itself cannot be its own container (the query styles its descendants).
- **Dark mode does nothing.** `color-scheme: light dark` must be set for `light-dark()` to return the dark value.
- **The contrast test says "not defined".** The token does not exist in the stylesheet being tested.
- **The keyboard scroll test fails now and then.** Keyboard scrolling is animated; wait with `expect.poll`.
