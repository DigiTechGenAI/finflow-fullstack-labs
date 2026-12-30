import { test, expect } from '@playwright/test';
import { PAGES, focused, gotoReady } from './pages.js';

// The expected Tab order follows the reading order. A radio group is one Tab stop.
const TAB_ORDER = {
  'index.html': ['Skip to main content', 'Dashboard', 'Send money', 'Send money from one of these accounts'],
  'transfer.html': ['Skip to main content', 'Dashboard', 'Send money',
    'Everyday account, FF00ASHA0001, 100.00 USD available', 'To', 'Amount', 'Currency', 'Reference (optional)',
    'Send money'],
};

for (const [file, expected] of Object.entries(TAB_ORDER)) {
  test(`${file}: Tab visits every control in reading order`, async ({ page }) => {
    await gotoReady(page, file);
    const visited = [];
    for (let i = 0; i < expected.length; i++) {
      await page.keyboard.press('Tab');
      visited.push((await focused(page)).text);   // label text, aria-label or content of the focused element
    }
    expect(visited).toEqual(expected);
  });
}

for (const file of PAGES) {
  test.describe(file, () => {
    test.beforeEach(async ({ page }) => gotoReady(page, file));

    test('uses no positive tabindex', async ({ page }) => {
      await expect(page.locator('[tabindex]:not([tabindex="0"]):not([tabindex="-1"])')).toHaveCount(0);
    });

    test('has no click handlers on elements a keyboard cannot reach', async ({ page }) => {
      await expect(page.locator('[onclick]:not(a, button)')).toHaveCount(0);
    });

    test('shows where keyboard focus is', async ({ page }) => {
      await page.keyboard.press('Tab');
      const outline = await page.evaluate(() => {
        const style = getComputedStyle(document.activeElement);
        return { style: style.outlineStyle, width: style.outlineWidth };
      });
      expect(outline.style).not.toBe('none');
      expect(parseFloat(outline.width)).toBeGreaterThanOrEqual(2);
    });
  });
}
