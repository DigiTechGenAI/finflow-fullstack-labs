import { test, expect } from '@playwright/test';
import { PAGES, gotoReady } from './pages.js';

// WCAG 2.2, 1.4.12 Text Spacing: the four values a user may set.
const TEXT_SPACING = `
  * { line-height: 1.5 !important; letter-spacing: 0.12em !important; word-spacing: 0.16em !important; }
  p { margin-block-end: 2em !important; }`;

// Elements that hide part of their content: overflow hidden or clip, with more content than room.
const clipped = (page) => page.evaluate(() => [...document.querySelectorAll('body *')]
  .filter((el) => {
    const style = getComputedStyle(el);
    const hides = ['hidden', 'clip'].includes(style.overflowX) || ['hidden', 'clip'].includes(style.overflowY);
    return hides && (el.scrollHeight > el.clientHeight + 1 || el.scrollWidth > el.clientWidth + 1);
  })
  .map((el) => el.tagName.toLowerCase() + (el.className ? '.' + el.className : '')));

const pageOverflows = (page) => page.evaluate(
  () => document.documentElement.scrollWidth > document.documentElement.clientWidth);

for (const file of PAGES) {
  test.describe(file, () => {
    for (const width of [320, 1280]) {
      test(`at ${width}px, user text spacing hides nothing`, async ({ page }) => {
        await page.setViewportSize({ width, height: 800 });
        await gotoReady(page, file);
        await page.addStyleTag({ content: TEXT_SPACING });
        expect(await clipped(page)).toEqual([]);
        expect(await pageOverflows(page)).toBe(false);
      });
    }

    test('text at 200% still fits (WCAG 1.4.4)', async ({ page }) => {
      // Raising the root font size is what a browser's text-size setting does to rem-based CSS.
      await page.setViewportSize({ width: 1280, height: 800 });
      await gotoReady(page, file);
      await page.addStyleTag({ content: 'html { font-size: 200% !important; }' });
      expect(await clipped(page)).toEqual([]);
      expect(await pageOverflows(page)).toBe(false);
      const size = await page.evaluate(() => parseFloat(getComputedStyle(document.querySelector('h1')).fontSize));
      expect(size).toBeGreaterThanOrEqual(2 * 1.75 * 16 - 1);   // --font-size-xl is 1.75rem
    });

    test('in forced-colours mode, focus and buttons stay visible', async ({ page }) => {
      await page.emulateMedia({ forcedColors: 'active' });
      await gotoReady(page, file);
      await page.keyboard.press('Tab');
      const outline = await page.evaluate(() => getComputedStyle(document.activeElement).outlineStyle);
      expect(outline).not.toBe('none');
      const button = page.getByRole('button');
      if (await button.count()) {
        const border = await button.evaluate((el) => {
          const s = getComputedStyle(el);
          return { style: s.borderTopStyle, width: parseFloat(s.borderTopWidth) };
        });
        expect(border.style).toBe('solid');
        expect(border.width).toBeGreaterThan(0);
      }
    });
  });
}
