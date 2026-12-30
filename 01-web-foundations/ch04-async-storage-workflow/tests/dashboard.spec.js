import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { gotoReady } from './pages.js';

const RECORDED = JSON.parse(readFileSync(new URL('./fixtures/chapter20-responses.json', import.meta.url), 'utf8'));
const ACCOUNTS = '**/api/v1/accounts';
const HISTORY = '**/api/v1/accounts/*/transactions*';
const fulfil = (name) => (route) => {
  const { status, headers, body } = RECORDED[name];
  return route.fulfill({ status, headers, body: JSON.stringify(body) });
};
const accounts = (page) => page.getByRole('region', { name: 'Your accounts' });
const activity = (page) => page.getByRole('region', { name: 'Recent activity' });

test('once loaded, the dashboard is exactly the reference page', async ({ page }) => {
  await gotoReady(page, 'index.html');
  const loaded = await page.getByRole('main').ariaSnapshot();
  await page.goto('dashboard-reference.html');
  expect(loaded).toBe(await page.getByRole('main').ariaSnapshot());
});

test('while loading, each section is busy and says so', async ({ page }) => {
  let release;
  const held = new Promise((resolve) => { release = resolve; });
  await page.route(ACCOUNTS, async (route) => { await held; await route.continue(); });
  await page.goto('index.html');
  await expect(accounts(page)).toHaveAttribute('aria-busy', 'true');
  await expect(accounts(page).getByRole('status')).toHaveText('Loading your accounts…');
  release();
  await expect(accounts(page)).toHaveAttribute('aria-busy', 'false');
  await expect(accounts(page).getByRole('status')).toHaveText('');
});

test('no accounts is a state of its own, not an error', async ({ page }) => {
  await page.route(ACCOUNTS, (route) => route.fulfill({ json: [] }));
  await gotoReady(page, 'index.html');
  await expect(accounts(page).getByRole('status')).toHaveText('You have no accounts yet.');
  await expect(accounts(page).getByRole('list')).toBeHidden();
  await expect(activity(page).getByRole('status')).toHaveText('No transfers yet.');
});

test('an account without transfers shows no empty table', async ({ page }) => {
  await page.route(HISTORY, fulfil('transactions-empty'));
  await gotoReady(page, 'index.html');
  await expect(activity(page).getByRole('status')).toHaveText('No transfers yet.');
  await expect(page.getByRole('table')).toBeHidden();
});

test('no connection: a message, then Try again loads the data and puts focus on the heading', async ({ page }) => {
  await page.route(ACCOUNTS, (route) => route.abort('internetdisconnected'));
  await gotoReady(page, 'index.html');
  await expect(accounts(page).getByRole('status'))
    .toHaveText('Your accounts could not be loaded. FinFlow could not be reached. Check your connection, then try again.');
  await expect(activity(page).getByRole('status')).toHaveText('Recent activity appears when your accounts have loaded.');

  await page.unroute(ACCOUNTS);
  await accounts(page).getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('heading', { name: 'Your accounts' })).toBeFocused();
  await expect(accounts(page)).toContainText('100.00 USD');
  await expect(page.getByRole('table')).toBeVisible();
});

test('a 503 says when to try again', async ({ page }) => {
  await page.route(ACCOUNTS, fulfil('transfer-risk-check-unavailable'));
  await gotoReady(page, 'index.html');
  await expect(accounts(page).getByRole('status'))
    .toHaveText('Your accounts could not be loaded. FinFlow is busy. Try again in 5 seconds.');
});

test('a 401 Problem Details gives a reference to quote, and no API text', async ({ page }) => {
  await page.route(ACCOUNTS, fulfil('accounts-unauthenticated'));
  await gotoReady(page, 'index.html');
  await expect(accounts(page).getByRole('status'))
    .toHaveText(/^Your accounts could not be loaded\. Try again later\. If you contact us, quote reference [0-9a-f]{32}\.$/);
});

test('an HTML page where JSON was expected is handled, not a crash', async ({ page }) => {
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route(ACCOUNTS, (route) => route.fulfill({ status: 200, contentType: 'text/html', body: '<form>Sign in</form>' }));
  await gotoReady(page, 'index.html');
  await expect(accounts(page).getByRole('status'))
    .toHaveText('Your accounts could not be loaded. Something went wrong on our side. Try again later.');
  expect(errors).toEqual([]);
});

test('an API that never answers times out after 10 seconds', async ({ page }) => {
  test.setTimeout(30_000);
  await page.route(ACCOUNTS, () => { /* never answered */ });
  await page.goto('index.html');
  await expect(accounts(page).getByRole('status'))
    .toHaveText('Your accounts could not be loaded. FinFlow took too long to answer. Try again.', { timeout: 15_000 });
});

test.describe('Show more transfers', () => {
  test('loads the next page with the cursor, then hides itself and keeps focus in the table', async ({ page }) => {
    const urls = [];
    page.on('request', (r) => { if (r.url().includes('/transactions')) urls.push(new URL(r.url())); });
    await gotoReady(page, 'index.html');
    const button = page.getByRole('button', { name: 'Show more transfers' });
    await button.focus();
    await page.keyboard.press('Enter');

    await expect(page.getByRole('table').locator('tbody tr')).toHaveCount(5);
    await expect(activity(page).getByRole('status')).toHaveText('2 more transfers shown. That is all of them.');
    await expect(button).toBeHidden();
    await expect(page.getByRole('region', { name: /^Recent transfers/ })).toBeFocused();
    expect(urls.map((u) => u.searchParams.has('cursor'))).toEqual([false, true]);
  });

  test('a double click sends one request and adds no duplicate rows', async ({ page }) => {
    let pages = 0;
    await page.route(HISTORY, async (route) => {
      if (new URL(route.request().url()).searchParams.has('cursor')) {
        pages += 1;
        await new Promise((resolve) => setTimeout(resolve, 300));
      }
      await route.continue();
    });
    await gotoReady(page, 'index.html');
    await page.getByRole('button', { name: 'Show more transfers' }).dblclick();
    await expect(page.getByRole('table').locator('tbody tr')).toHaveCount(5);
    expect(pages).toBe(1);
  });

  test('a failed page keeps the button, so the user can try again', async ({ page }) => {
    await gotoReady(page, 'index.html');
    await page.route(HISTORY, (route) => route.abort('internetdisconnected'));
    await page.getByRole('button', { name: 'Show more transfers' }).click();
    await expect(activity(page).getByRole('status')).toHaveText(/^More transfers could not be loaded\./);
    await page.unroute(HISTORY);
    await page.getByRole('button', { name: 'Show more transfers' }).click();
    await expect(page.getByRole('table').locator('tbody tr')).toHaveCount(5);
  });
});
