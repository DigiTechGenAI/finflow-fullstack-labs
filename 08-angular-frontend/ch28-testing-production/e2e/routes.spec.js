// The routed app in Chromium, light and dark: axe on each main page (Chapter 1's rule set), deep links that
// survive reload and Back, focus and titles after navigation, and code a customer must never download.
import { readdirSync, readFileSync } from 'node:fs';
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'];
const USD = '/accounts/aaaaaaaa-0000-4000-8000-000000000001';
const EUR = '/accounts/aaaaaaaa-0000-4000-8000-000000000002';

const PAGES = [
  { url: '/accounts', heading: 'Your accounts' },
  { url: USD, heading: 'Your accounts', ready: 'table' },
  { url: '/accounts/bbbbbbbb-0000-4000-8000-000000000009', heading: 'Page not found' },
  { url: '/teller', heading: 'This page is not available to you' },
  { url: '/signed-out', heading: 'You are signed out' },
];

for (const { url, heading, ready } of PAGES) {
  test(`no axe violations at ${url}`, async ({ page }) => {
    await page.goto(url);
    await expect(page.getByRole('heading', { level: 1, name: heading })).toBeVisible();
    if (ready) await expect(page.getByRole(ready)).toBeVisible();
    await expect(page).toHaveURL(url);                                   // the address the user asked for
    const results = await new AxeBuilder({ page }).withTags(TAGS).analyze();
    expect(results.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`)).toEqual([]);
  });
}

test('a deep link survives reload, and Back and Forward move between accounts', async ({ page }) => {
  await page.goto(USD);
  await expect(page).toHaveTitle('Activity, USD account FF00ASHA0001 · FinFlow');
  await page.reload();
  await expect(page.getByRole('table', { name: 'Recent activity, all entries, newest first' })).toBeVisible();
  await page.getByRole('link', { name: 'Show activity for FF00ASHA0002' }).click();
  await expect(page).toHaveURL(EUR);
  await page.goBack();
  await expect(page).toHaveTitle('Activity, USD account FF00ASHA0001 · FinFlow');
  await expect(page.getByRole('row')).toHaveCount(21);                   // header + the first page of 20
  await page.goForward();
  await expect(page.getByText('No activity on FF00ASHA0002 yet.')).toBeVisible();
});

test('by keyboard: following an account link moves focus to its activity, and marks it as the current page', async ({ page }) => {
  await page.goto('/accounts');
  const eur = page.getByRole('link', { name: 'Show activity for FF00ASHA0002' });
  await eur.focus();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 2, name: 'Recent activity, EUR account FF00ASHA0002' })).toBeFocused();
  await expect(eur).toHaveAttribute('aria-current', 'page');
  await expect(page.getByRole('link', { name: 'Accounts', exact: true })).toHaveAttribute('aria-current', 'true');
});

test('the skip link moves focus to the main content', async ({ page }) => {
  await page.goto('/accounts');
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('main')).toBeFocused();
});

test('a customer never downloads the teller or admin code, even by typing their addresses', async ({ page }) => {
  const dir = 'dist/finflow-web-mock/browser';
  const lazy = readdirSync(dir).filter((f) => f.endsWith('.js'))
    .filter((f) => /Teller tools|Administration tools/.test(readFileSync(`${dir}/${f}`, 'utf8')));
  expect(lazy).toHaveLength(2);
  const scripts = [];
  page.on('request', (request) => { if (request.url().endsWith('.js')) scripts.push(request.url().split('/').pop()); });
  await page.goto('/teller');
  await expect(page.getByRole('heading', { level: 1, name: 'This page is not available to you' })).toBeVisible();
  await page.goto('/admin');
  await expect(page.getByRole('heading', { level: 1, name: 'This page is not available to you' })).toBeVisible();
  expect(scripts.filter((s) => lazy.includes(s))).toEqual([]);
  expect(scripts.length).toBeGreaterThan(0);
});
