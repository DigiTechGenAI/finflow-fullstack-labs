import { test, expect } from '@playwright/test';

test.describe('transfer form', () => {
  test.beforeEach(async ({ page }) => page.goto('transfer.html'));

  test('groups the source accounts under a legend', async ({ page }) => {
    const group = page.getByRole('group', { name: 'From account' });
    await expect(group.getByRole('radio')).toHaveCount(2);
    await expect(group.getByRole('radio', { name: /^Everyday account, FF00ASHA0001/ })).toBeChecked();
  });

  test('every control has a visible label', async ({ page }) => {
    await expect(page.getByLabel('To', { exact: true })).toHaveJSProperty('tagName', 'SELECT');
    await expect(page.getByLabel('Amount', { exact: true })).toHaveJSProperty('tagName', 'INPUT');
    await expect(page.getByLabel('Currency', { exact: true })).toHaveJSProperty('tagName', 'SELECT');
    await expect(page.getByLabel('Reference (optional)')).toHaveJSProperty('tagName', 'INPUT');
    await expect(page.getByRole('button', { name: 'Send money' })).toHaveAttribute('type', 'submit');
  });

  test('keeps the amount as text, never a number input', async ({ page }) => {
    const amount = page.getByLabel('Amount', { exact: true });
    await expect(amount).toHaveAttribute('type', 'text');
    await expect(amount).toHaveAttribute('inputmode', 'decimal');
    await expect(amount).toHaveAttribute('autocomplete', 'transaction-amount');
  });

  test('connects hints to their fields', async ({ page }) => {
    await expect(page.getByLabel('Amount', { exact: true }))
      .toHaveAccessibleDescription('Numbers only, with up to two decimal places, for example 25.00');
    await expect(page.getByLabel('Reference (optional)'))
      .toHaveAccessibleDescription('Shown to the payee. Up to 140 characters.');
  });

  test('mirrors the API limits: required fields and a 140-character reference', async ({ page }) => {
    for (const label of ['To', 'Amount', 'Currency']) {
      await expect(page.getByLabel(label, { exact: true })).toHaveAttribute('required', '');
    }
    await expect(page.getByLabel('Reference (optional)')).toHaveAttribute('maxlength', '140');
  });

  test('names each control as the API field it will fill', async ({ page }) => {
    const names = await page.locator('form').locator('input, select').evaluateAll(
      (controls) => [...new Set(controls.map((c) => c.name))]);
    expect(names).toEqual(['sourceAccountId', 'destinationAccountId', 'amount', 'currency', 'reference']);
  });
});

test.describe('transfer form after the API rejected it', () => {
  test.beforeEach(async ({ page }) => page.goto('transfer-errors.html'));

  test('says so in the page title', async ({ page }) => {
    await expect(page).toHaveTitle(/^Error: /);
  });

  test('lists every problem in a summary that links to the field', async ({ page }) => {
    const summary = page.getByRole('region', { name: /^There are 2 problems/ });
    await expect(summary.getByRole('link')).toHaveText([
      'To: choose who receives the money',
      'Amount: must be a plain decimal such as 250.00',
    ]);
    await expect(summary.getByRole('link', { name: /^Amount/ })).toHaveAttribute('href', '#amount');
  });

  test('following a summary link moves focus to the field (verified in Chromium)', async ({ page }) => {
    await page.getByRole('link', { name: /^Amount: / }).click();
    await expect(page.getByLabel('Amount', { exact: true })).toBeFocused();
  });

  test('marks each field in error and reads the error with the hint', async ({ page }) => {
    const amount = page.getByLabel('Amount', { exact: true });
    await expect(amount).toHaveAttribute('aria-invalid', 'true');
    await expect(amount).toHaveAccessibleDescription(
      'Numbers only, with up to two decimal places, for example 25.00 Error: must be a plain decimal such as 250.00');
    await expect(page.getByLabel('To', { exact: true })).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByLabel('Currency', { exact: true })).not.toHaveAttribute('aria-invalid');
  });

  test('keeps what the user typed', async ({ page }) => {
    await expect(page.getByLabel('Amount', { exact: true })).toHaveValue('12.3.4');
  });
});
