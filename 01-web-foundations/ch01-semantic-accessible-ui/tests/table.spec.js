import { test, expect } from '@playwright/test';

test.describe('recent activity table', () => {
  test.beforeEach(async ({ page }) => page.goto('index.html'));

  test('is a data table named by its caption', async ({ page }) => {
    await expect(page.getByRole('table', { name: /^Last three transactions/ })).toBeVisible();
  });

  test('has column headers and a row header in every row', async ({ page }) => {
    const table = page.getByRole('table');
    await expect(table.getByRole('columnheader')).toHaveText(['Date', 'Description', 'Type', 'Amount', 'Balance after']);
    await expect(table.getByRole('rowheader')).toHaveCount(3);
  });

  test('states debit or credit in words and every amount carries its currency', async ({ page }) => {
    const rows = page.getByRole('table').locator('tbody tr');
    await expect(rows).toHaveCount(3);
    for (const row of await rows.all()) {
      const cells = row.getByRole('cell');
      await expect(cells.nth(1)).toHaveText(/^(Debit|Credit)$/);
      await expect(cells.nth(2)).toHaveText(/^[−+]\d+\.\d{2} (USD|EUR)$/);
      await expect(cells.nth(3)).toHaveText(/^\d+\.\d{2} (USD|EUR)$/);
    }
  });

  test('shows each account balance with its currency', async ({ page }) => {
    const accounts = page.getByRole('region', { name: 'Your accounts' });
    await expect(accounts).toContainText('100.00 USD');
    await expect(accounts).toContainText('50.00 EUR');
  });
});
