// The same modules the Node tests import, loaded by Chromium through an import map: no bundler, no build.
import { test, expect } from '@playwright/test';

const page_ = (impl, tz = 'UTC') => `/tests/browser/statement.html?impl=${impl}&tz=${encodeURIComponent(tz)}`;

test.describe('the package in Chromium', () => {
  test('renders the recorded statement with exact amounts and running balances', async ({ page }, info) => {
    const errors = [];
    page.on('pageerror', (e) => errors.push(e.message));
    await page.goto(page_(info.project.metadata.impl));
    await page.waitForLoadState('networkidle');
    expect(errors).toEqual([]);                       // a script that died says why, rather than timing out
    await expect(page.locator('html')).toHaveAttribute('data-ready', 'true');
    await expect(page.locator('#balance')).toHaveText('$97.50');
    await expect(page.locator('#lines tr')).toHaveText([
      /DEBIT\s*\$2\.50\s*\$97\.50/, /CREDIT\s*\$5\.00\s*\$100\.00/, /DEBIT\s*\$10\.00\s*\$95\.00/]);
    await expect(page.locator('#net')).toHaveText('-$7.50');
  });

  test.describe('in a browser whose own zone is UTC+14', () => {
    test.use({ timezoneId: 'Pacific/Kiritimati' });

    test('days follow the zone the page asks for, not the browser\'s', async ({ page }, info) => {
      // The recorded entries were made at 04:41 UTC on 18 December: the 17th in New York, the 18th in Kiritimati.
      await page.goto(page_(info.project.metadata.impl, 'America/New_York'));
      await expect(page.locator('html')).toHaveAttribute('data-ready', 'true');
      expect(await page.evaluate(() => new Date('2026-12-18T04:41:12Z').getDate())).toBe(18);
      await expect(page.locator('#lines tr td:first-child')).toHaveText(['2026-12-17', '2026-12-17', '2026-12-17']);
    });
  });

  test('values the package returns cannot be changed by the page', async ({ page }, info) => {
    // Code passed to page.evaluate runs as a classic script, not a module, so it is in sloppy mode: a write to a
    // frozen object is ignored without an error. (In a module, as in the Node tests, the same write throws.)
    await page.goto(page_(info.project.metadata.impl));       // only the import map is needed, not the rendered page
    const result = await page.evaluate(async () => {
      const { money, accountsFromApi } = await import('@finflow/client');
      const responses = await (await fetch('/tests/fixtures/chapter20-responses.json')).json();
      const [account] = accountsFromApi(responses.accounts.body);
      account.balance.minor = 0n;
      account.status = 'CLOSED';
      return { minor: String(account.balance.minor), status: account.status, frozenMoney: Object.isFrozen(money('1', 'USD')) };
    });
    expect(result).toEqual({ minor: '9750', status: 'ACTIVE', frozenMoney: true });
  });

  test('only the mapped name resolves: a file path inside the package is not a module specifier', async ({ page }, info) => {
    await page.goto(page_(info.project.metadata.impl));       // only the import map is needed, not the rendered page
    const message = await page.evaluate(() => import('@finflow/client/dist/money.js').then(() => 'loaded', (e) => `${e.name}: ${e.message}`));
    expect(message).toMatch(/^TypeError: Failed to resolve module specifier '@finflow\/client\/dist\/money\.js'/);
  });
});
