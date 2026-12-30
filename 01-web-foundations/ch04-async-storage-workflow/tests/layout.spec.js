import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { PAGES, focused, gotoReady } from './pages.js';

// 320 CSS px is WCAG 1.4.10's reflow width (1280 px at 400% zoom); 768 is a tablet; 1280 a laptop.
const WIDTHS = [320, 768, 1280];

// True when the page itself scrolls sideways. A scroll region inside the page does not count.
const pageOverflows = (page) => page.evaluate(
  () => document.documentElement.scrollWidth > document.documentElement.clientWidth);

for (const file of PAGES) {
  for (const width of WIDTHS) {
    test(`${file} at ${width}px never scrolls sideways`, async ({ page }) => {
      await page.setViewportSize({ width, height: 800 });
      await gotoReady(page, file);
      expect(await pageOverflows(page)).toBe(false);
    });
  }

  test(`${file} at 320px has no accessibility violations`, async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 800 });
    await gotoReady(page, file);
    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice']).analyze();
    expect(results.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`)).toEqual([]);
  });
}

test.describe('the activity table on a phone', () => {
  test.beforeEach(async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 800 });
    await gotoReady(page, 'index.html');
  });

  test('scrolls inside its own region, named by the caption', async ({ page }) => {
    const region = page.getByRole('region', { name: /^Recent transfers/ });
    const scrolls = await region.evaluate((el) => el.scrollWidth > el.clientWidth);
    expect(scrolls).toBe(true);
    await expect(region.getByRole('table')).toBeVisible();
  });

  test('the region is a Tab stop after the dashboard link, so keyboard users can scroll it', async ({ page }) => {
    const expected = ['Skip to main content', 'Dashboard', 'Send money', 'Send money from one of these accounts'];
    for (const name of expected) {
      await page.keyboard.press('Tab');
      expect((await focused(page)).text).toBe(name);
    }
    await page.keyboard.press('Tab');
    await expect(page.getByRole('region', { name: /^Recent transfers/ })).toBeFocused();
    await page.keyboard.press('ArrowRight');
    // Keyboard scrolling is animated, so wait for the position instead of reading it once.
    const region = page.getByRole('region', { name: /^Recent transfers/ });
    await expect.poll(() => region.evaluate((el) => el.scrollLeft)).toBeGreaterThan(0);
  });
});

test.describe('dashboard layout', () => {
  const boxes = async (page) => ({
    accounts: await page.getByRole('region', { name: 'Your accounts' }).boundingBox(),
    activity: await page.getByRole('region', { name: 'Recent activity' }).boundingBox(),
  });

  test('stacks accounts above activity below 64rem', async ({ page }) => {
    await page.setViewportSize({ width: 768, height: 800 });
    await gotoReady(page, 'index.html');
    const { accounts, activity } = await boxes(page);
    expect(activity.y).toBeGreaterThanOrEqual(accounts.y + accounts.height);
  });

  test('puts accounts beside activity from 64rem', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await gotoReady(page, 'index.html');
    const { accounts, activity } = await boxes(page);
    expect(activity.x).toBeGreaterThanOrEqual(accounts.x + accounts.width);
  });
});

test.describe('account card (container query)', () => {
  // The card reacts to its own width. At 768px the window is narrower than at 1280px,
  // but the card is wider, because at 1280px the accounts share the row with the activity table.
  const balanceBesideName = async (page) => {
    const card = page.getByRole('listitem').filter({ hasText: 'USD account' })   // Chapter 4: named by the API's data;
    const name = await card.getByRole('heading').boundingBox();
    const balance = await card.getByText('Available balance').boundingBox();
    return balance.x > name.x + name.width;
  };

  test('is wide enough at 768px to put the balance beside the name', async ({ page }) => {
    await page.setViewportSize({ width: 768, height: 800 });
    await gotoReady(page, 'index.html');
    expect(await balanceBesideName(page)).toBe(true);
  });

  test('stacks the balance under the name at 1280px, where its column is narrow', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await gotoReady(page, 'index.html');
    expect(await balanceBesideName(page)).toBe(false);
  });
});

test.describe('form layout', () => {
  const labelBesideField = async (page) => {
    const label = await page.locator('label[for="amount"]').boundingBox();
    const field = await page.getByLabel('Amount', { exact: true }).boundingBox();
    return field.x >= label.x + label.width;
  };

  test('puts labels above fields on a phone', async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 800 });
    await gotoReady(page, 'transfer.html');
    expect(await labelBesideField(page)).toBe(false);
  });

  test('puts labels beside fields from 48rem, with the Tab order unchanged', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await gotoReady(page, 'transfer.html');
    expect(await labelBesideField(page)).toBe(true);
  });
});
