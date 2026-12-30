import { test, expect } from '@playwright/test';

// The other tests bypass CSP (see playwright.config.js). These open a context that enforces it.
test.describe('Content Security Policy', () => {
  for (const file of ['index.html', 'transfer.html', 'transfer-errors.html']) {
    test(`${file} declares a policy that allows only its own origin`, async ({ browser, baseURL }) => {
      const context = await browser.newContext({ bypassCSP: false, baseURL });
      const page = await context.newPage();
      await page.goto(file);
      await expect(page.locator('meta[http-equiv="Content-Security-Policy"]'))
        .toHaveAttribute('content', "default-src 'self'");
      await context.close();
    });
  }

  test('an injected inline script is blocked and reported', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ bypassCSP: false, baseURL });
    const page = await context.newPage();
    await page.goto('transfer.html');
    const result = await page.evaluate(() => new Promise((resolve) => {
      document.addEventListener('securitypolicyviolation', (e) => resolve({ ran: window.injected === true, directive: e.effectiveDirective }));
      const script = document.createElement('script');
      script.textContent = 'window.injected = true;';
      document.body.append(script);
      setTimeout(() => resolve({ ran: window.injected === true, directive: null }), 1000);
    }));
    expect(result).toEqual({ ran: false, directive: 'script-src-elem' });
    await context.close();
  });

  test('the form still works with the policy enforced', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ bypassCSP: false, baseURL });
    const page = await context.newPage();
    await page.goto('transfer.html');
    await page.getByRole('button', { name: 'Send money' }).click();
    await expect(page.getByRole('region', { name: /problems? with this transfer/ })).toBeFocused();
    await context.close();
  });
});
