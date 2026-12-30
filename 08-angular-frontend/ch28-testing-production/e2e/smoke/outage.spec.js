// Chapter 28, scenario 10: the API goes down while Asha is using FinFlow. The web container answers for it with a
// 502 Problem (web/default.conf.template); the app must tell the truth on both kinds of screen:
//  - a transfer sent into the outage: "We don't know yet" - never "failed" - because the browser cannot know;
//  - an account screen: FinFlow cannot be reached, so the screen cannot be shown - and nothing more is claimed.
// Then the API comes back and the balance shows what really happened. This test stops and starts the API container
// of the Chapter 20 stack (FINFLOW_API_CONTAINER, default ch20-finflow-api-1): run it only on a stack you started.
import { execFileSync } from 'node:child_process';
import { test, expect } from '@playwright/test';
import { BEN, USD, describePage, signIn, usdCents, watchViolations } from './stack.js';

const API_CONTAINER = process.env.FINFLOW_API_CONTAINER ?? 'ch20-finflow-api-1';
const docker = (...args) => execFileSync('docker', args, { encoding: 'utf8' }).trim();

test.afterEach(async ({ page }, info) => describePage(page, info));
test.afterAll(() => {
  // Whatever happened above, leave the API running.
  if (docker('inspect', '--format', '{{.State.Running}}', API_CONTAINER) !== 'true') docker('start', API_CONTAINER);
});

test('the API stops during a transfer: "we don\'t know yet", then the truth once it is back @smoke', async ({ page }) => {
  test.setTimeout(180_000);
  const violations = await watchViolations(page);
  const token = await signIn(page);
  const before = await usdCents(page);

  await page.getByRole('link', { name: 'Move money' }).click();
  await page.getByLabel('From').selectOption(USD);
  await page.getByLabel('To').selectOption(BEN);
  await page.getByLabel('Amount').fill('3.75');
  await page.getByLabel('Reference (optional)').fill('Chapter 28 outage');
  await page.getByRole('button', { name: 'Review transfer' }).click();

  docker('stop', API_CONTAINER);
  const answer = page.waitForResponse((r) => r.url().endsWith('/api/v1/transfers'));
  await page.getByRole('button', { name: /^Send / }).click();
  const gateway = await answer;
  expect([gateway.status(), gateway.headers()['content-type']]).toEqual([502, 'application/problem+json']);
  expect((await gateway.json()).type).toBe('https://finflow.example/problems/gateway-unreachable');
  await expect(page.getByRole('heading', { name: "We don't know yet whether this transfer went through" })).toBeVisible();
  await expect(page.getByText('We lost contact with FinFlow before it answered.')).toBeVisible();

  await page.getByRole('link', { name: "See the account's activity" }).click();
  await expect(page.getByRole('alert')).toHaveText(
    'FinFlow cannot be reached at the moment, so this cannot be shown. Try again in a few minutes.');

  docker('start', API_CONTAINER);
  await expect.poll(async () => (await page.request.get(`/api/v1/accounts`, { headers: { Authorization: `Bearer ${token}` } })).status(),
    { timeout: 120_000, intervals: [2_000] }).toBe(200);

  // The request never reached the API (the gateway could not connect), so no money moved - which only the API knows.
  expect(await usdCents(page)).toBe(before);
  expect(violations).toEqual([]);
});
