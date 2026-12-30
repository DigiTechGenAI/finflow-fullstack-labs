// Chapter 26. The transfer form in Chromium against the mock API, light and dark: accessibility at every step,
// keyboard use, one request for a double click, and an unclear outcome that is checked again without paying twice.
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'];
const USD = 'aaaaaaaa-0000-4000-8000-000000000001';
const BEN = 'bbbbbbbb-0000-4000-8000-000000000001';

test.beforeEach(async ({ request, page }) => {
  await request.post('/__mock/reset');                 // the mock keeps balances in memory
  await page.goto('/transfers/new');
  await expect(page.getByRole('heading', { level: 1, name: 'Move money' })).toBeVisible();
});

async function noAxeViolations(page) {
  const results = await new AxeBuilder({ page }).withTags(TAGS).analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`)).toEqual([]);
}

async function fillIn(page, amount = '25.50') {
  await page.getByLabel('From').selectOption(USD);
  await page.getByLabel('To').selectOption(BEN);
  await page.getByLabel('Amount').fill(amount);
  await page.getByLabel('Reference (optional)').fill('Rent share');
}

/** Every POST /api/v1/transfers the page sends, with its Idempotency-Key. */
function recordTransfers(page) {
  const keys = [];
  page.on('request', (request) => {
    if (request.method() === 'POST' && request.url().endsWith('/api/v1/transfers')) keys.push(request.headers()['idempotency-key']);
  });
  return keys;
}

test('no axe violations on the form, its errors, the review and the result', async ({ page }) => {
  await expect(page.getByLabel('From').locator('option')).toHaveCount(3);
  await noAxeViolations(page);
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await expect(page.getByRole('heading', { name: 'There is a problem' })).toBeFocused();
  await noAxeViolations(page);
  await fillIn(page);
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await expect(page.getByRole('heading', { name: 'Check your transfer' })).toBeFocused();
  await noAxeViolations(page);
  await page.getByRole('button', { name: 'Send $25.50' }).click();
  await expect(page.getByRole('heading', { name: 'Transfer complete' })).toBeFocused();
  await noAxeViolations(page);
});

test('the whole transfer can be made with the keyboard', async ({ page }) => {
  await page.getByRole('link', { name: 'Move money' }).focus();
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('From')).toBeFocused();
  await page.keyboard.press('ArrowDown');                // the first account (Chromium changes a closed select)
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('To')).toBeFocused();
  for (let i = 0; i < 3; i++) await page.keyboard.press('ArrowDown');   // Ben, the third destination
  await page.keyboard.press('Tab');
  await page.keyboard.type('12.34');
  await page.keyboard.press('Enter');                    // submits the form
  await expect(page.getByRole('heading', { name: 'Check your transfer' })).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: 'Send $12.34' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Transfer complete' })).toBeFocused();
  await expect(page.getByRole('status')).toHaveText('$12.34 has been sent to Ben, USD account FF00BENC0001.');
});

test('a double click on Send sends one request, and the balance moves once', async ({ page }) => {
  const keys = recordTransfers(page);
  await fillIn(page);
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await page.getByRole('button', { name: 'Send $25.50' }).dblclick();
  await expect(page.getByRole('heading', { name: 'Transfer complete' })).toBeVisible();
  expect(keys).toHaveLength(1);
  await page.getByRole('link', { name: 'See the activity of the account it came from' }).click();
  await expect(page.locator('ff-account-list li').first()).toContainText('$74.50');
});

test('lost answers: "We don\'t know yet", then Check again finds the one transfer already made', async ({ page }) => {
  const keys = recordTransfers(page);
  // The server receives each request and answers, but the answer never reaches the page: the worst case.
  await page.route('**/api/v1/transfers', async (route) => {
    await route.fetch();
    await route.abort('failed');
  });
  await fillIn(page);
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await page.getByRole('button', { name: 'Send $25.50' }).click();
  await expect(page.getByRole('heading', { name: "We don't know yet whether this transfer went through" })).toBeFocused();
  await noAxeViolations(page);
  await page.unroute('**/api/v1/transfers');
  await page.getByRole('button', { name: 'Check again' }).click();
  await expect(page.getByRole('heading', { name: 'This transfer was already made' })).toBeFocused();
  expect(keys.length).toBeGreaterThanOrEqual(2);         // the client's own retries, then Check again
  expect(new Set(keys).size).toBe(1);                    // every one of them with the same key
  await page.getByRole('link', { name: 'See the activity of the account it came from' }).click();
  await expect(page.locator('ff-account-list li').first()).toContainText('$74.50');   // paid once, not 2+ times
});

test('the API\'s refusal is shown on the field it is about', async ({ page }) => {
  await fillIn(page, '150');                             // Asha's USD account holds $100.00
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await page.getByRole('button', { name: 'Send $150.00' }).click();
  await expect(page.getByRole('heading', { name: 'There is a problem' })).toBeFocused();
  await expect(page.getByLabel('Amount')).toHaveAttribute('aria-invalid', 'true');
  await expect(page.getByLabel('Amount')).toHaveAccessibleDescription(/There is not enough money in this account for this transfer\./);
  await expect(page.getByLabel('Amount')).toHaveValue('150');
});
