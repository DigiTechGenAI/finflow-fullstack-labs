// Chapter 26. Asha's journey on the real stack: sign in at Keycloak (Authorization Code + PKCE), move money,
// survive lost answers without paying twice, match the browser's trace ID with the API's, reload, sign out.
// Chapter 27: all of it under the app's Content-Security-Policy, with no violation on the app's pages; and the real
// API's keyset paging, which the history table's Load more relies on.
// Chapter 28: the same journey, now against the shipping image (nginx, /config.json) instead of a test server.
import { test, expect } from '@playwright/test';
import { APP, BEN, KEYCLOAK, PASSWORD, USD, describePage, usdCents, watchViolations } from './stack.js';

/** The balances are reloaded after a transfer; until the answer arrives the page shows the previous ones. */
async function expectUsdCents(page, cents) {
  await expect.poll(() => usdCents(page)).toBe(cents);
}

/**
 * Wait for a clear outcome. On a stack that has just started, the API's 2-second risk check can time out (the
 * WireMock container is still cold) and the API answers 503: the page then says "We don't know yet", and the
 * customer checks again - with the same key, so it cannot pay twice.
 */
async function untilDone(page) {
  const done = page.getByRole('heading', { name: /^(Transfer complete|This transfer was already made)$/ });
  const unclear = page.getByRole('heading', { name: "We don't know yet whether this transfer went through" });
  for (let tries = 0; tries < 3; tries++) {
    await expect(done.or(unclear)).toBeVisible({ timeout: 40_000 });
    if (await done.isVisible()) return;
    console.log('Unclear outcome (risk check unavailable?): checking again with the same key');
    await page.getByRole('button', { name: 'Check again' }).click();
  }
  await expect(done).toBeVisible();
}

async function transfer(page, amount) {
  await page.getByRole('link', { name: 'Move money' }).click();
  await page.getByLabel('From').selectOption(USD);
  await page.getByLabel('To').selectOption(BEN);
  await page.getByLabel('Amount').fill(amount);
  await page.getByLabel('Reference (optional)').fill('Chapter 26 stack journey');
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await page.getByRole('button', { name: /^Send / }).click();
}

test.afterEach(async ({ page }, info) => describePage(page, info));

test('Asha signs in, moves money once despite lost answers, and signs out @smoke', async ({ page }) => {
  expect(PASSWORD, 'set FINFLOW_REALM_FILE or FINFLOW_DEMO_PASSWORD').toBeTruthy();
  const sent = [];
  page.on('request', (r) => sent.push({ url: r.url(), method: r.method(), headers: r.headers() }));
  const violations = await watchViolations(page);

  // 1. Not signed in: the guards send the visitor to the signed-out page. The container sends the CSP, with the
  //    Keycloak origin it derived from its FINFLOW_OIDC_AUTHORITY, and says which version is running.
  const first = await page.goto('/');
  expect(first.headers()['content-security-policy']).toContain(`connect-src 'self' ${KEYCLOAK};`);
  expect(first.headers()['cache-control']).toBe('no-cache');
  await expect(page.getByRole('heading', { level: 1, name: 'You are signed out' })).toBeVisible();
  await expect(page.getByText('Version 28.0.0')).toBeVisible();

  // 2. Sign in at Keycloak's own page; back with ?code=... which the app exchanges (PKCE) and removes.
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.waitForURL(`${KEYCLOAK}/**`);
  const authorize = sent.find((r) => r.url.startsWith(`${KEYCLOAK}/realms/finflow/protocol/openid-connect/auth`));
  const query = new URL(authorize.url).searchParams;
  expect([query.get('client_id'), query.get('response_type'), query.get('code_challenge_method')]).toEqual(['finflow-web', 'code', 'S256']);
  await page.getByLabel(/username/i).fill('asha');
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: /sign in/i }).click();
  await expect(page.getByText('Signed in as Asha · 2 accounts')).toBeVisible();
  await expect(page).toHaveURL(`${APP}/accounts`);          // no code or state left in the address

  // 3. The token goes to the API only, and is kept in memory only.
  const apiCall = sent.find((r) => r.url.startsWith(`${APP}/api/`) && r.headers.authorization);
  const token = apiCall.headers.authorization.replace('Bearer ', '');
  expect(sent.filter((r) => r.url.startsWith(KEYCLOAK) && r.headers.authorization)).toEqual([]);
  const stored = await page.evaluate(() => [localStorage, sessionStorage]
    .flatMap((s) => Array.from({ length: s.length }, (_, i) => s.getItem(s.key(i)))).join('\n'));
  expect(stored).not.toContain(token);
  expect(stored).not.toContain(token.split('.')[1]);

  // 4. A transfer: done, and the balance moves by exactly that amount.
  const before = await usdCents(page);
  await transfer(page, '2.50');
  await untilDone(page);
  await expectUsdCents(page, before - 250n);

  // 5. Lost answers: the API receives every attempt and answers; the page hears nothing back.
  const keys = [];
  await page.route('**/api/v1/transfers', async (route) => {
    keys.push(route.request().headers()['idempotency-key']);
    await route.fetch();
    await route.abort('failed');
  });
  await transfer(page, '1.25');
  await expect(page.getByRole('heading', { name: "We don't know yet whether this transfer went through" })).toBeVisible();
  await page.unroute('**/api/v1/transfers');
  await page.getByRole('button', { name: 'Check again' }).click();
  await untilDone(page);
  expect(keys.length).toBeGreaterThanOrEqual(2);
  expect(new Set(keys).size).toBe(1);
  await expectUsdCents(page, before - 250n - 125n);                        // 1.25 taken once, not keys.length times

  // 6. A refusal carries the trace the browser started: traceparent's trace ID = Problem Details traceId.
  const refusal = page.waitForResponse((r) => r.url().endsWith('/api/v1/transfers') && r.status() === 422);
  await transfer(page, '9999.00');                                         // more than Asha's USD balance
  const response = await refusal;
  const traceparent = response.request().headers()['traceparent'];
  expect(traceparent).toMatch(/^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/);
  const problem = await response.json();
  expect(problem.type).toBe('https://finflow.example/problems/insufficient-funds');
  expect(problem.traceId).toBe(traceparent.split('-')[1]);
  await expect(page.getByLabel('Amount')).toHaveAccessibleDescription(/There is not enough money in this account for this transfer\./);

  // 6b. After those transfers, the real API pages history with an opaque cursor: newest first, no entry twice, the last page says so.
  const pages = [];
  let cursor = null;
  do {
    const query = new URLSearchParams({ size: '1', ...(cursor ? { cursor } : {}) });
    const answer = await page.request.get(`/api/v1/accounts/${USD}/transactions?${query}`, { headers: { Authorization: `Bearer ${token}` } });
    expect(answer.status()).toBe(200);
    const body = await answer.json();
    pages.push(body.items);
    cursor = body.nextCursor;
  } while (cursor !== null && pages.length < 50);
  const entries = pages.flat();
  expect(pages.length).toBeGreaterThan(1);
  expect(new Set(entries.map((e) => e.entryId)).size).toBe(entries.length);
  const times = entries.map((e) => e.createdAt);
  expect(times).toEqual(times.toSorted().reverse());

  // 7. Reload: the tokens are gone with the page. Signing in again needs no password: Keycloak's session is alive.
  await page.reload();
  await expect(page.getByRole('heading', { level: 1, name: 'You are signed out' })).toBeVisible();
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByText('Signed in as Asha · 2 accounts')).toBeVisible();

  // 8. Sign out ends the Keycloak session as well: signing in now asks for the password again.
  await page.getByRole('button', { name: 'Sign out' }).click();
  await page.waitForURL(`${APP}/signed-out`);
  await expect(page.getByRole('heading', { level: 1, name: 'You are signed out' })).toBeVisible();
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByLabel('Password', { exact: true })).toBeVisible();

  // 9. Under the CSP, nothing on the app's pages was blocked: not the code exchange, not the API, not sign-out.
  expect(violations).toEqual([]);
});
