// The accounts screen in Chromium, both colour schemes: no axe violations (Chapter 1's rule set), real
// accessible names, the skip link, and switching accounts by keyboard.
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'];

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('table', { name: 'Recent activity, USD account FF00ASHA0001, newest first' })).toBeVisible();
});

test('no axe violations once the accounts and activity have loaded', async ({ page }) => {
  const results = await new AxeBuilder({ page }).withTags(TAGS).analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`)).toEqual([]);
});

test('each button is named for its account, and the keyboard can switch accounts', async ({ page }) => {
  const eur = page.getByRole('button', { name: 'Show activity for FF00ASHA0002' });
  await expect(page.getByRole('button', { name: 'Show activity for FF00ASHA0001' })).toHaveAttribute('aria-pressed', 'true');
  await eur.focus();
  await page.keyboard.press('Enter');
  await expect(eur).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByText('No activity on FF00ASHA0002 yet.')).toBeVisible();
});

test('the skip link moves focus to the main content', async ({ page }) => {
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('main')).toBeFocused();
});
