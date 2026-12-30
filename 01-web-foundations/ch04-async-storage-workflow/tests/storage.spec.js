import { test, expect } from '@playwright/test';
import { gotoReady } from './pages.js';

const theme = (page) => page.getByLabel('Theme');
const surface = (page) => page.evaluate(() => {
  const style = getComputedStyle(document.body);
  return { background: style.backgroundColor, text: style.color };
});

test('after a full journey, Web Storage holds only the theme, and there are no cookies', async ({ page, context }) => {
  await gotoReady(page, 'index.html');
  await page.getByRole('button', { name: 'Show more transfers' }).click();
  await theme(page).selectOption('dark');
  await page.getByRole('link', { name: 'Send money from one of these accounts' }).click();
  await page.getByLabel('To', { exact: true }).selectOption({ label: 'Ben Carter, FF00BENC0001' });
  await page.getByLabel('Amount', { exact: true }).fill('150.00');      // recorded answer: insufficient funds
  await page.getByRole('button', { name: 'Send money' }).click();
  await expect(page.getByRole('region', { name: 'There is 1 problem with this transfer' })).toBeVisible();
  await page.getByLabel('Amount', { exact: true }).fill('17.00');
  await page.getByLabel('Reference (optional)').fill('Rent share');
  await page.getByRole('button', { name: 'Send money' }).click();
  await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeVisible();

  const stored = await page.evaluate(() => ({
    local: Object.fromEntries(Object.entries(localStorage)),
    session: Object.fromEntries(Object.entries(sessionStorage)),
  }));
  expect(stored).toEqual({ local: { 'finflow.theme': 'dark' }, session: {} });
  expect(await context.cookies()).toEqual([]);
});

test('choosing Dark looks exactly like a device set to dark', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'dark' });
  await gotoReady(page, 'index.html');
  const deviceDark = await surface(page);

  await page.emulateMedia({ colorScheme: 'light' });
  await theme(page).selectOption('dark');
  expect(await surface(page)).toEqual(deviceDark);
  await theme(page).selectOption('light');
  expect(await surface(page)).not.toEqual(deviceDark);
});

test('the saved theme is in place before the page body exists', async ({ page }) => {
  await gotoReady(page, 'index.html');
  await theme(page).selectOption('dark');
  await page.addInitScript(() => {
    // Runs before the page's own scripts. Record the theme at the moment the parser creates <body>.
    new MutationObserver((changes, observer) => {
      if (document.body) {
        window.themeWhenBodyAppeared = document.documentElement.dataset.theme ?? 'none';
        observer.disconnect();
      }
    }).observe(document, { childList: true, subtree: true });
  });
  await page.reload();
  expect(await page.evaluate(() => window.themeWhenBodyAppeared)).toBe('dark');
  await expect(theme(page)).toHaveValue('dark');
});

test('"Same as my device" removes the stored preference', async ({ page }) => {
  await gotoReady(page, 'index.html');
  await theme(page).selectOption('dark');
  await theme(page).selectOption('system');
  expect(await page.evaluate(() => localStorage.length)).toBe(0);
  await expect(page.locator('html')).not.toHaveAttribute('data-theme');
});

test('a choice made in one tab applies in the others', async ({ context }) => {
  const one = await context.newPage();
  const two = await context.newPage();
  await gotoReady(one, 'index.html');
  await gotoReady(two, 'transfer.html');
  await theme(one).selectOption('dark');
  await expect(two.locator('html')).toHaveAttribute('data-theme', 'dark');
  await expect(theme(two)).toHaveValue('dark');
});

test('the pages still work when storage is blocked', async ({ page }) => {
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.addInitScript(() => {
    for (const name of ['getItem', 'setItem', 'removeItem']) {
      Storage.prototype[name] = () => { throw new DOMException('Blocked', 'SecurityError'); };
    }
  });
  await gotoReady(page, 'index.html');
  await expect(page.getByRole('region', { name: 'Your accounts' })).toContainText('100.00 USD');
  await theme(page).selectOption('dark');
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  expect(errors).toEqual([]);
});
