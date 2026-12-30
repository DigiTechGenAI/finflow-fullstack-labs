// Chapter 22 in Chromium: the API is answered by page.route with the recorded responses, with delays and failures.
import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

const recorded = JSON.parse(readFileSync(new URL('../fixtures/chapter20-responses.json', import.meta.url), 'utf8'));
const reply = (route, name) => route.fulfill({ status: recorded[name].status, headers: recorded[name].headers, body: JSON.stringify(recorded[name].body) })
  .catch(() => {});                                     // the page may have cancelled the request meanwhile
const open = async (page, impl) => {
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  await page.goto(`/tests/browser/transfers.html?impl=${impl}`);
  await expect(page.locator('html')).toHaveAttribute('data-ready', 'true');
  return errors;
};

test('switching accounts: the slow answer for the first account never replaces the second', async ({ page }, info) => {
  await page.route('**/api/v1/accounts/*/transactions*', async (route) => {
    if (route.request().url().includes('-000000000001/')) {
      await new Promise((resolve) => setTimeout(resolve, 800));
      await reply(route, 'transactions-page-1');            // three entries
    } else {
      await reply(route, 'transactions-page-2');            // two entries
    }
  });
  const errors = await open(page, info.project.metadata.impl);
  await page.getByRole('button', { name: 'FF00ASHA0001' }).click();
  await page.getByRole('button', { name: 'FF00ASHA0002' }).click();
  await expect(page.locator('#statement-status')).toHaveText('2 entries');
  await page.waitForTimeout(1200);                          // past the moment the first answer would arrive
  await expect(page.locator('#statement')).toHaveAttribute('data-account', 'aaaaaaaa-0000-4000-8000-000000000002');
  await expect(page.locator('#statement li')).toHaveCount(2);
  expect(errors).toEqual([]);
});

test('a double click on Send money sends one request', async ({ page }, info) => {
  const keys = [];
  await page.route('**/api/v1/transfers', async (route) => {
    keys.push(route.request().headers()['idempotency-key']);
    await new Promise((resolve) => setTimeout(resolve, 300));
    await reply(route, 'transfer-created');
  });
  await open(page, info.project.metadata.impl);
  await page.getByRole('button', { name: 'Send money' }).dblclick();
  await expect(page.locator('#send-status')).toHaveText('Sent $25.00.');
  expect(keys).toHaveLength(1);
});

test('a lost answer: the browser retries by itself with the same key, and the server replays the transfer', async ({ page }, info) => {
  const keys = [];
  await page.route('**/api/v1/transfers', async (route) => {
    keys.push(route.request().headers()['idempotency-key']);
    if (keys.length === 1) await route.abort('connectionreset');   // as if the answer were lost on the way back
    else await reply(route, 'transfer-replayed');
  });
  await open(page, info.project.metadata.impl);
  await page.getByRole('button', { name: 'Send money' }).click();
  await expect(page.locator('#send-status')).toHaveText('Sent $25.00.');
  expect(keys).toHaveLength(2);
  expect(keys[1]).toBe(keys[0]);
});
