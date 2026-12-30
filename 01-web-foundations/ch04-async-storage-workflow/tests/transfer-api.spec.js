import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

const RECORDED = JSON.parse(readFileSync(new URL('./fixtures/chapter20-responses.json', import.meta.url), 'utf8'));
const TRANSFERS = '**/api/v1/transfers';
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

async function fill(page, amount) {
  await page.getByLabel('To', { exact: true }).selectOption({ label: 'Ben Carter, FF00BENC0001' });
  await page.getByLabel('Amount', { exact: true }).fill(amount);
}
const send = (page) => page.getByRole('button', { name: 'Send money' }).click();

test.beforeEach(async ({ page }) => {
  page.keys = [];
  page.on('request', (r) => {
    if (r.method() === 'POST' && r.url().endsWith('/api/v1/transfers')) page.keys.push(r.headers()['idempotency-key']);
  });
  await page.goto('transfer.html');
});

test('a transfer is sent once, with a random Idempotency-Key, even after a double click', async ({ page }) => {
  await fill(page, '12.00');
  await page.getByRole('button', { name: 'Send money' }).dblclick();
  await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeFocused();
  expect(page.keys).toHaveLength(1);
  expect(page.keys[0]).toMatch(UUID);
});

test('after a lost connection, sending again reuses the key and makes one transfer', async ({ page, request }) => {
  let first = true;
  await page.route(TRANSFERS, (route) => {
    if (first) { first = false; return route.abort('connectionreset'); }
    return route.continue();
  });
  await fill(page, '13.00');
  await send(page);
  await expect(page.getByRole('region', { name: 'There is 1 problem with this transfer' })).toBeFocused();
  await expect(page.getByRole('main')).toContainText(
    'We could not confirm the transfer: FinFlow could not be reached. Choose Send money again; it will not be sent twice.');

  await send(page);
  await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeVisible();
  expect(page.keys).toHaveLength(2);
  expect(page.keys[1]).toBe(page.keys[0]);
  const made = await request.get(`api/v1/__mock/transfers?key=${page.keys[0]}`);
  expect(await made.json()).toEqual({ count: 1 });
});

test('after a 503, the message says when, and sending again reuses the key', async ({ page }) => {
  let first = true;
  await page.route(TRANSFERS, (route) => {
    if (!first) return route.continue();
    first = false;
    const { status, headers, body } = RECORDED['transfer-risk-check-unavailable'];
    return route.fulfill({ status, headers, body: JSON.stringify(body) });
  });
  await fill(page, '14.00');
  await send(page);
  await expect(page.getByRole('main')).toContainText(
    'The transfer was not sent: FinFlow could not complete its checks. Send again in 5 seconds; it will not be sent twice.');
  await send(page);
  await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeVisible();
  expect(page.keys[1]).toBe(page.keys[0]);
});

test('a final answer (422) ends the attempt: the next send uses a new key', async ({ page }) => {
  await fill(page, '150.00');                   // the recorded answer: insufficient funds
  await send(page);
  await expect(page.getByLabel('Amount', { exact: true })).toHaveAccessibleDescription(/more than the available balance/);
  await send(page);
  await expect(page.getByLabel('Amount', { exact: true })).toHaveAccessibleDescription(/more than the available balance/);
  expect(page.keys).toHaveLength(2);
  expect(page.keys[1]).not.toBe(page.keys[0]);
});

test('changing the transfer after a failure uses a new key', async ({ page }) => {
  await page.route(TRANSFERS, (route) => route.abort('connectionreset'), { times: 1 });
  await fill(page, '15.00');
  await send(page);
  await expect(page.getByRole('main')).toContainText('We could not confirm the transfer');
  await page.getByLabel('Amount', { exact: true }).fill('16.00');
  await send(page);
  await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeVisible();
  expect(page.keys[1]).not.toBe(page.keys[0]);
});

test('a replayed answer tells the user the transfer was not sent again', async ({ page }) => {
  await page.route(TRANSFERS, (route) => {
    const { status, headers, body } = RECORDED['transfer-replayed'];
    return route.fulfill({ status, headers, body: JSON.stringify(body) });
  });
  await fill(page, '25.00');
  await send(page);
  await expect(page.getByRole('main')).toContainText('This transfer had already been sent. It was not sent again.');
});
