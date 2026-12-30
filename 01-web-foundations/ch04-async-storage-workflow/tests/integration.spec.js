// Scenario 10 preview: a front end calling an API on another origin. Two different layers stop it, and the
// script sees the same thing both times: a TypeError and no response. Only the browser console says why.
import { test, expect } from '@playwright/test';

const OTHER_ORIGIN = 'http://127.0.0.1:4174/api/v1/accounts';   // the starter's server: a different port

const tryFetch = (url) => fetch(url).then(() => 'answered', (error) => error.name);

test('with the page\'s CSP, a call to another origin is blocked by connect-src', async ({ browser, baseURL }) => {
  const context = await browser.newContext({ bypassCSP: false, baseURL });
  const page = await context.newPage();
  await page.goto('index.html');
  const result = await page.evaluate(async (url) => {
    const violation = new Promise((resolve) =>
      document.addEventListener('securitypolicyviolation', (e) => resolve(e.effectiveDirective), { once: true }));
    const outcome = await fetch(url).then(() => 'answered', (error) => error.name);
    return { outcome, directive: await violation };
  }, OTHER_ORIGIN);
  expect(result).toEqual({ outcome: 'TypeError', directive: 'connect-src' });
  await context.close();
});

test('without CSP, the same call is blocked by CORS: the other origin did not allow it', async ({ page }) => {
  const console = [];
  page.on('console', (message) => console.push(message.text()));
  await page.goto('index.html');
  expect(await page.evaluate(tryFetch, OTHER_ORIGIN)).toBe('TypeError');
  await expect.poll(() => console.join('\n')).toMatch(/blocked by CORS policy/);
});

test('a refused connection looks the same to the script', async ({ page }) => {
  await page.goto('index.html');
  expect(await page.evaluate(tryFetch, 'http://127.0.0.1:9/api/v1/accounts')).toBe('TypeError');
});
