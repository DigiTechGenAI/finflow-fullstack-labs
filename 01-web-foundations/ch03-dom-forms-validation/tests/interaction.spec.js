import { test, expect } from '@playwright/test';

// The payload the API stored and echoed back unchanged (tests/fixtures/server-verdicts.json).
const MARKUP = '<img src=x onerror=alert(1)>';

test.describe('transfer form behaviour', () => {
  test.beforeEach(async ({ page }) => {
    page.on('dialog', (dialog) => { throw new Error(`Unexpected dialog: ${dialog.message()}`); });
    await page.goto('transfer.html');
  });

  test('has no inline event handlers or inline scripts', async ({ page }) => {
    const inline = await page.evaluate(() => [...document.querySelectorAll('*')].flatMap((el) =>
      [...el.attributes].filter((a) => a.name.startsWith('on')).map((a) => `${el.tagName}[${a.name}]`))
      .concat([...document.scripts].filter((s) => !s.src).map(() => 'inline <script>')));
    expect(inline).toEqual([]);
  });

  test('the script takes over validation from the browser', async ({ page }) => {
    await expect(page.locator('form')).toHaveJSProperty('noValidate', true);
  });

  test('a rejected submit shows exactly the markup of Chapter 1\'s error page', async ({ page }) => {
    await page.getByLabel('Amount', { exact: true }).fill('12.3.4');
    await page.getByRole('button', { name: 'Send money' }).click();

    await expect(page.getByRole('region', { name: /^There are 2 problems/ })).toBeFocused();
    await expect(page).toHaveTitle(/^Error: Send money/);
    const rendered = await page.getByRole('main').ariaSnapshot();

    await page.goto('transfer-errors.html');
    expect(rendered).toBe(await page.getByRole('main').ariaSnapshot());
  });

  test('says nothing while the user is still filling the form in', async ({ page }) => {
    await page.getByLabel('Amount', { exact: true }).fill('abc');
    await page.getByLabel('Amount', { exact: true }).blur();
    await expect(page.locator('.field-error')).toHaveCount(0);
  });

  test('after the first attempt, fixing a field removes its error on change', async ({ page }) => {
    await page.getByLabel('Amount', { exact: true }).fill('abc');
    await page.getByRole('button', { name: 'Send money' }).click();
    await expect(page.getByRole('region', { name: /^There are 2 problems/ })).toBeVisible();

    await page.getByLabel('To', { exact: true }).selectOption({ label: 'Ben Carter, FF00BENC0001' });
    await expect(page.getByRole('region', { name: 'There is 1 problem with this transfer' })).toBeVisible();
    await expect(page.getByLabel('To', { exact: true })).not.toHaveAttribute('aria-invalid');
    await expect(page.getByLabel('Amount', { exact: true })).toHaveAttribute('aria-invalid', 'true');
  });

  test('the currency follows the account the money is sent from', async ({ page }) => {
    await page.getByRole('radio', { name: /^Travel account/ }).check();
    await expect(page.getByLabel('Currency', { exact: true })).toHaveValue('EUR');
  });

  test('a summary link moves focus to its field', async ({ page }) => {
    await page.getByRole('button', { name: 'Send money' }).click();
    await page.getByRole('link', { name: /^Amount: / }).click();
    await expect(page.getByLabel('Amount', { exact: true })).toBeFocused();
  });

  test('an answer only the server can give appears on the right field', async ({ page }) => {
    await page.getByLabel('To', { exact: true }).selectOption({ label: 'Ben Carter, FF00BENC0001' });
    await page.getByLabel('Amount', { exact: true }).fill('150.00');
    await page.getByRole('button', { name: 'Send money' }).click();

    await expect(page.getByRole('region', { name: 'There is 1 problem with this transfer' })).toBeFocused();
    await expect(page.getByLabel('Amount', { exact: true }))
      .toHaveAccessibleDescription(/Error: is more than the available balance$/);
    await expect(page.getByRole('main')).not.toContainText('aaaaaaaa-');   // the API's detail is not shown
  });

  test('a successful transfer shows a confirmation and moves focus to it', async ({ page }) => {
    await page.getByLabel('To', { exact: true }).selectOption({ label: 'Ben Carter, FF00BENC0001' });
    await page.getByLabel('Amount', { exact: true }).fill('25.00');
    await page.getByRole('button', { name: 'Send money' }).click();

    await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeFocused();
    await expect(page.getByRole('main')).toContainText('25.00 USD');
    await expect(page.locator('form')).toBeHidden();
  });

  test('markup in the reference is shown as text and never runs', async ({ page }) => {
    await page.getByLabel('To', { exact: true }).selectOption({ label: 'Ben Carter, FF00BENC0001' });
    await page.getByLabel('Amount', { exact: true }).fill('10.00');
    await page.getByLabel('Reference (optional)').fill(MARKUP);
    await page.getByRole('button', { name: 'Send money' }).click();

    await expect(page.getByRole('heading', { name: 'Transfer sent' })).toBeVisible();
    await expect(page.getByRole('main')).toContainText(MARKUP);
    await expect(page.locator('main img')).toHaveCount(0);
  });
});

test('without JavaScript the browser\'s own checks still apply', async ({ browser, baseURL }) => {
  const context = await browser.newContext({ javaScriptEnabled: false, baseURL });
  const page = await context.newPage();
  await page.goto('transfer.html');
  await expect(page.locator('form')).toHaveJSProperty('noValidate', false);
  await expect(page.getByLabel('Amount', { exact: true })).toHaveAttribute('required', '');
  await context.close();
});
