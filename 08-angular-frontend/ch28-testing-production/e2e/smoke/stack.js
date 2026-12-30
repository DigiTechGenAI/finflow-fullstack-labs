// Chapter 28. What the @smoke journeys share. They run against the web container (compose.yaml, on
// http://localhost:4200) in front of the real Chapter 20 stack - the image that ships, not a dev server.
// Local only. The password is the realm's demo password, read from the realm file (FINFLOW_REALM_FILE) or given as
// FINFLOW_DEMO_PASSWORD: local test data, never a real credential.
import { readFileSync } from 'node:fs';
import { expect } from '@playwright/test';

const realm = process.env.FINFLOW_REALM_FILE;
export const PASSWORD = process.env.FINFLOW_DEMO_PASSWORD
  ?? (realm && JSON.parse(readFileSync(realm, 'utf8')).users.find((u) => u.username === 'asha').credentials[0].value);
export const APP = 'http://localhost:4200';
export const KEYCLOAK = `http://localhost:${process.env.FINFLOW_KEYCLOAK_PORT ?? '8180'}`;
export const USD = 'aaaaaaaa-0000-4000-8000-000000000001';
export const EUR = 'aaaaaaaa-0000-4000-8000-000000000002';
export const BEN = 'bbbbbbbb-0000-4000-8000-000000000001';

/** CSP violations on the app's own pages (Keycloak's pages have Keycloak's own policy), kept across reloads. */
export async function watchViolations(page) {
  const violations = [];
  await page.exposeFunction('reportViolation', (text) => violations.push(text));
  await page.addInitScript((app) => {
    if (location.origin !== app) return;
    document.addEventListener('securitypolicyviolation', (e) => globalThis.reportViolation(`${e.violatedDirective} ${e.blockedURI}`));
  }, APP);
  return violations;
}

/** Signed out -> Keycloak's page -> back, signed in. Returns the access token the app sends to the API. */
export async function signIn(page) {
  expect(PASSWORD, 'set FINFLOW_REALM_FILE or FINFLOW_DEMO_PASSWORD').toBeTruthy();
  const tokens = [];
  const listener = (r) => {
    const auth = r.headers().authorization;
    if (r.url().startsWith(`${APP}/api/`) && auth) tokens.push(auth.replace('Bearer ', ''));
  };
  page.on('request', listener);
  await page.goto('/');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.getByLabel(/username/i).fill('asha');
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: /sign in/i }).click();
  await expect(page.getByText('Signed in as Asha · 2 accounts')).toBeVisible();
  page.off('request', listener);
  return tokens.at(-1);
}

/** The USD balance on the accounts page, in cents (never a float), reached through the app's own link. */
export async function usdCents(page) {
  if (!page.url().endsWith('/accounts')) await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  const balance = page.locator('ff-account-list li').first().locator('.balance');
  await expect(balance).toBeVisible();
  return BigInt((await balance.innerText()).replace(/[^0-9]/g, ''));
}

/** When a journey fails, say what the page showed: a real stack has more ways to fail than a mock. */
export async function describePage(page, info) {
  if (info.status !== info.expectedStatus) console.log(`Page at ${page.url()}:\n${await page.locator('body').innerText().catch(() => '(none)')}`);
}
