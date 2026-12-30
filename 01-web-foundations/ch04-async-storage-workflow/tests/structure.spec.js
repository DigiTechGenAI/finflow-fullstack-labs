import { test, expect } from '@playwright/test';
import { PAGES, gotoReady } from './pages.js';

for (const file of PAGES) {
  test.describe(file, () => {
    test.beforeEach(async ({ page }) => gotoReady(page, file));

    test('declares its language and has a descriptive title', async ({ page }) => {
      await expect(page.locator('html')).toHaveAttribute('lang', 'en');
      await expect(page).toHaveTitle(/^(Error: )?(Dashboard|Send money) – FinFlow/);
    });

    test('has one h1 and never skips a heading level', async ({ page }) => {
      await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
      const levels = await page.locator('h1, h2, h3, h4, h5, h6').evaluateAll(
        (headings) => headings.map((h) => Number(h.tagName[1])));
      expect(levels[0]).toBe(1);
      for (let i = 1; i < levels.length; i++) {
        expect(levels[i], `heading ${i + 1} follows an h${levels[i - 1]}`).toBeLessThanOrEqual(levels[i - 1] + 1);
      }
    });

    test('has exactly one of each landmark', async ({ page }) => {
      await expect(page.getByRole('banner')).toHaveCount(1);
      await expect(page.getByRole('navigation', { name: 'Main' })).toHaveCount(1);
      await expect(page.getByRole('main')).toHaveCount(1);
      await expect(page.getByRole('contentinfo')).toHaveCount(1);
    });

    test('the first Tab reaches a skip link that moves focus to the main content', async ({ page }) => {
      await page.keyboard.press('Tab');
      await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
      await page.keyboard.press('Enter');
      await expect(page.getByRole('main')).toBeFocused();
    });

    test('marks the current page in the navigation', async ({ page }) => {
      const current = file === 'index.html' ? 'Dashboard' : 'Send money';
      await expect(page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: current }))
        .toHaveAttribute('aria-current', 'page');
    });
  });
}
