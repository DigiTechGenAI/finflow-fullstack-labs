// Chapter 27: the gap Chapter 26 left. The access token lives 300 seconds (Chapter 20's realm). Signed in, Asha
// leaves the page open past that; the library must have renewed the token with the refresh token (silentRenew,
// useRefreshToken), so her next action still works, with a new token, and without a trip to Keycloak's page.
// Local only; the password comes from the realm file (FINFLOW_REALM_FILE) or FINFLOW_DEMO_PASSWORD.
import { readFileSync } from 'node:fs';
import { test, expect } from '@playwright/test';

const realm = process.env.FINFLOW_REALM_FILE;
const PASSWORD = process.env.FINFLOW_DEMO_PASSWORD
  ?? (realm && JSON.parse(readFileSync(realm, 'utf8')).users.find((u) => u.username === 'asha').credentials[0].value);
const KEYCLOAK = 'http://localhost:8180';
const LIFESPAN_S = 300;

test('the access token is renewed with the refresh token before Asha notices', async ({ page }) => {
  expect(PASSWORD, 'set FINFLOW_REALM_FILE or FINFLOW_DEMO_PASSWORD').toBeTruthy();
  const sent = [];
  page.on('request', (r) => sent.push({ at: Date.now(), url: r.url(), headers: r.headers(), body: r.postData() ?? '' }));
  const violations = [];
  await page.exposeFunction('reportViolation', (text) => violations.push(text));
  await page.addInitScript(() => {
    if (location.origin !== 'http://localhost:4200') return;
    document.addEventListener('securitypolicyviolation', (e) => globalThis.reportViolation(`${e.violatedDirective} ${e.blockedURI}`));
  });

  await page.goto('/');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.getByLabel(/username/i).fill('asha');
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: /sign in/i }).click();
  await expect(page.getByText('Signed in as Asha · 2 accounts')).toBeVisible();
  const bearer = (r) => r.url.startsWith('http://localhost:4200/api/') && r.headers.authorization;
  const firstToken = sent.find(bearer).headers.authorization;
  const signedInAt = Date.now();

  // Wait past the token's lifespan, with the page open and nothing clicked.
  await page.waitForTimeout((LIFESPAN_S + 30) * 1000);

  await page.getByRole('link', { name: 'Move money' }).click();
  await expect(page.getByLabel('Amount')).toBeVisible();
  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await expect(page.getByText('Signed in as Asha · 2 accounts')).toBeVisible();
  const later = sent.filter((r) => r.at > signedInAt + LIFESPAN_S * 1000 && bearer(r));
  expect(later.length).toBeGreaterThan(0);
  expect(later.every((r) => r.headers.authorization !== firstToken)).toBe(true);

  const renewals = sent.filter((r) => r.url === `${KEYCLOAK}/realms/finflow/protocol/openid-connect/token`
    && new URLSearchParams(r.body).get('grant_type') === 'refresh_token');
  expect(renewals.length).toBeGreaterThan(0);
  expect(sent.filter((r) => r.at > signedInAt && r.url.startsWith(`${KEYCLOAK}/realms/finflow/protocol/openid-connect/auth`))).toEqual([]);
  expect(violations).toEqual([]);
});
