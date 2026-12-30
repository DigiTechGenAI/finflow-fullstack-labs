// Chapter 27 (ADR-027): the page's security headers, and proof that they are enforced. Every page used here must
// produce no CSP violation; then two deliberate attempts must be blocked: markup into innerHTML (Trusted Types)
// and the policy behind bypassSecurityTrust*. Also: the transfer code is downloaded only when it is needed.
import { test, expect } from '@playwright/test';

const USD = '/accounts/aaaaaaaa-0000-4000-8000-000000000001';

/** Collects the page's CSP violation reports (securitypolicyviolation events), from the first script on. */
async function watchViolations(page) {
  await page.addInitScript(() => {
    globalThis.__violations = [];
    document.addEventListener('securitypolicyviolation', (e) => globalThis.__violations.push(`${e.violatedDirective} ${e.blockedURI}`));
  });
  return () => page.evaluate(() => globalThis.__violations);
}

test.beforeEach(async ({ request }) => {
  await request.post('/__mock/reset');
});

test('the app is served with a Content-Security-Policy and two other security headers', async ({ page }) => {
  const response = await page.goto('/accounts');
  const headers = response.headers();
  const csp = Object.fromEntries(headers['content-security-policy'].split('; ').map((d) => [d.split(' ')[0], d.slice(d.indexOf(' ') + 1)]));
  expect(csp).toEqual({
    'default-src': "'self'", 'script-src': "'self'", 'style-src': "'self'", 'img-src': "'self' data:",
    'connect-src': "'self'", 'object-src': "'none'", 'base-uri': "'self'", 'form-action': "'self'",
    'frame-ancestors': "'none'", 'require-trusted-types-for': "'script'", 'trusted-types': 'angular',
  });
  expect(headers['referrer-policy']).toBe('no-referrer');
  expect(headers['x-content-type-options']).toBe('nosniff');
});

test('no CSP violations while using the app: accounts, older activity, a transfer from form to result', async ({ page }) => {
  const violations = await watchViolations(page);
  await page.goto(USD);
  await page.getByRole('button', { name: 'Load older activity' }).click();
  await expect(page.getByRole('row')).toHaveCount(41);
  await page.getByRole('link', { name: 'Move money' }).click();
  await page.getByLabel('From').selectOption({ label: 'USD account FF00ASHA0001 ($100.00)' });
  await page.getByLabel('To').selectOption({ label: 'Ben, USD account FF00BENC0001' });
  await page.getByLabel('Amount').fill('1.25');
  await page.getByLabel('Reference (optional)').fill('<img src=x onerror="globalThis.pwned=1">');
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await expect(page.getByText('<img src=x onerror="globalThis.pwned=1">')).toBeVisible();
  await page.getByRole('button', { name: 'Send $1.25' }).click();
  await expect(page.getByRole('heading', { name: 'Transfer complete' })).toBeVisible();
  expect(await page.evaluate(() => globalThis.pwned)).toBeUndefined();
  expect(await violations()).toEqual([]);
});

test('the CSP is enforced: markup into innerHTML and the bypass policy are both blocked, and reported', async ({ page }) => {
  const violations = await watchViolations(page);
  await page.goto('/accounts');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  const attempts = await page.evaluate(() => {
    const tryIt = (f) => { try { f(); return 'allowed'; } catch (e) { return e.name; } };
    return {
      innerHTML: tryIt(() => { document.body.insertAdjacentElement('beforeend', document.createElement('div')).innerHTML = '<b>x</b>'; }),
      bypassPolicy: tryIt(() => globalThis.trustedTypes.createPolicy('angular#unsafe-bypass', { createHTML: (s) => s })),
    };
  });
  expect(attempts).toEqual({ innerHTML: 'TypeError', bypassPolicy: 'TypeError' });
  await expect.poll(violations).toEqual(expect.arrayContaining([
    expect.stringMatching(/^require-trusted-types-for /), expect.stringMatching(/^trusted-types /),
  ]));
});

test('the transfer code is downloaded only when a customer opens Move money', async ({ page }) => {
  const scripts = [];
  page.on('response', async (r) => { if (r.url().endsWith('.js')) scripts.push(await r.text()); });
  await page.goto(USD);
  await expect(page.getByRole('table')).toBeVisible();
  const has = (text) => scripts.some((s) => s.includes(text));
  expect(has('Review transfer')).toBe(false);
  await page.getByRole('link', { name: 'Move money' }).click();
  await expect(page.getByRole('button', { name: 'Review transfer' })).toBeVisible();
  await expect.poll(() => has('Review transfer')).toBe(true);
});
