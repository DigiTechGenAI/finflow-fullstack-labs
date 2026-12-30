// Chapter 27: the history table in Chromium, light and dark. Older activity a page at a time (scenario 4), by
// keyboard and with a screen reader's view of it (axe, the status message, focus); the page at 320 CSS pixels.
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'];
const USD = '/accounts/aaaaaaaa-0000-4000-8000-000000000001';
const axe = async (page) => (await new AxeBuilder({ page }).withTags(TAGS).analyze())
  .violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);

test.beforeEach(async ({ request }) => {
  await request.post('/__mock/reset');
});

test('older activity by keyboard: one message per page, focus kept, then moved to the end of the list', async ({ page }) => {
  await page.goto(USD);
  const table = page.getByRole('table', { name: 'Recent activity, all entries, newest first' });
  await expect(table.getByRole('row')).toHaveCount(21);                 // header + the first 20
  const more = page.getByRole('button', { name: 'Load older activity' });
  await more.focus();
  await page.keyboard.press('Enter');
  await expect(table.getByRole('row')).toHaveCount(41);
  await expect(page.getByTestId('history-status')).toHaveText('20 older entries loaded, 40 in all.');
  await expect(more).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(table.getByRole('row')).toHaveCount(46);
  await expect(page.getByText('All 45 entries are shown.')).toBeFocused();
  await expect(page.getByTestId('history-status')).toHaveText('5 older entries loaded, 45 in all. That is all of them.');
  expect(await axe(page)).toEqual([]);
});

test('each page is asked for with the cursor of the one before; nothing is fetched in full', async ({ page }) => {
  const asked = [];
  page.on('request', (r) => { if (r.url().includes('/transactions')) asked.push(new URL(r.url()).search); });
  await page.goto(USD);
  await page.getByRole('button', { name: 'Load older activity' }).click();
  await expect(page.getByRole('row')).toHaveCount(41);
  await page.getByRole('button', { name: 'Load older activity' }).click();
  await expect(page.getByRole('row')).toHaveCount(46);
  expect(asked.map((q) => new URLSearchParams(q).has('cursor'))).toEqual([false, true, true]);
  expect(new Set(asked).size).toBe(3);
});

test('while a page loads, the table is marked busy and the button says so', async ({ page }) => {
  await page.goto(USD);
  await expect(page.getByRole('row')).toHaveCount(21);
  let release;
  await page.route('**/transactions?cursor=*', async (route) => {
    await new Promise((resolve) => { release = resolve; });
    await route.continue();
  });
  await page.getByRole('button', { name: 'Load older activity' }).click();
  await expect(page.getByRole('button', { name: 'Loading older activity…' })).toHaveAttribute('aria-disabled', 'true');
  await expect(page.locator('.table-scroll')).toHaveAttribute('aria-busy', 'true');
  expect(await axe(page)).toEqual([]);
  release();
  await expect(page.getByRole('row')).toHaveCount(41);
  await expect(page.locator('.table-scroll')).toHaveAttribute('aria-busy', 'false');
});

test.describe('at 320 CSS pixels (WCAG 1.4.10 reflow)', () => {
  test.use({ viewport: { width: 320, height: 640 } });

  for (const url of ['/accounts', USD, '/transfers/new']) {
    test(`${url}: no page-level sideways scrolling; only the table region scrolls`, async ({ page }) => {
      await page.goto(url);
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      if (url === USD) await expect(page.getByRole('table')).toBeVisible();
      if (url === '/transfers/new') await expect(page.getByLabel('Amount')).toBeVisible();
      const widths = await page.evaluate(() => ({ page: document.documentElement.scrollWidth, view: document.documentElement.clientWidth }));
      expect(widths.page).toBeLessThanOrEqual(widths.view);
      if (url === USD) {
        const region = await page.locator('.table-scroll').evaluate((e) => ({ scroll: e.scrollWidth, client: e.clientWidth }));
        expect(region.scroll).toBeGreaterThan(region.client);              // the table scrolls inside its region
        await expect(page.locator('.table-scroll')).toHaveAttribute('tabindex', '0');
      }
      expect(await axe(page)).toEqual([]);
    });
  }
});

test('buttons are at least 24 by 24 CSS pixels (WCAG 2.2, 2.5.8), and nothing is fixed over the content', async ({ page }) => {
  for (const url of [USD, '/transfers/new']) {
    await page.goto(url);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    if (url === USD) await expect(page.getByRole('table')).toBeVisible();
    const small = await page.locator('button').evaluateAll((buttons) => buttons
      .map((b) => ({ text: b.textContent.trim(), box: b.getBoundingClientRect() }))
      .filter(({ box }) => box.width > 0 && (box.width < 24 || box.height < 24))
      .map(({ text }) => text));
    expect(small).toEqual([]);
    // WCAG 2.4.11: a focused control cannot be hidden by a sticky or fixed bar if there is none.
    const covering = await page.evaluate(() => [...document.querySelectorAll('body *')]
      .filter((e) => ['fixed', 'sticky'].includes(getComputedStyle(e).position)).map((e) => e.tagName));
    expect(covering).toEqual([]);
  }
});
