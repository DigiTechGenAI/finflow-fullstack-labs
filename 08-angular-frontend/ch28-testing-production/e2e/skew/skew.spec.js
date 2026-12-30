// Chapter 28 (scenario 10, AC6): a page loaded before a deployment asks for a lazy chunk the new deployment no longer
// has. The app reloads once, at the address the customer was going to, and the new version takes over. If the new
// version cannot load either, it says so - one reload, never a loop. Mock build (simulated sign-in), so a reload
// keeps the customer signed in; with real sign-in it would end a session kept in memory (core/updates.ts).
import { test, expect } from '@playwright/test';
import { deploy, prepare } from './deployments.js';

let names;
test.beforeAll(() => { names = prepare(); });

async function openOldVersion(page) {
  deploy('a');
  const loads = [];
  page.on('load', () => loads.push(new URL(page.url()).pathname));
  const scripts = [];
  page.on('response', (r) => { if (r.url().endsWith('.js')) scripts.push([r.url().split('/').pop(), r.status()]); });
  await page.goto('/accounts');
  await expect(page.getByRole('heading', { level: 1, name: 'Your accounts' })).toBeVisible();
  return { loads, scripts };
}

test('a newer deployment: Move money reloads once and opens the new version\'s transfer page', async ({ page }) => {
  const { loads, scripts } = await openOldVersion(page);
  deploy('b');
  await page.getByRole('link', { name: 'Move money' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Move money' })).toBeVisible();
  expect(new URL(page.url()).pathname).toBe('/transfers/new');
  expect(loads).toEqual(['/accounts', '/transfers/new']);                       // the first load, and one reload
  expect(scripts).toContainEqual([names.old, 404]);
  expect(scripts).toContainEqual([names.renamed, 200]);
});

test('a broken deployment: one reload, then "FinFlow has been updated" - no loop', async ({ page }) => {
  const { loads, scripts } = await openOldVersion(page);
  deploy('broken');
  await page.getByRole('link', { name: 'Move money' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'FinFlow has been updated' })).toBeVisible();
  await expect(page).toHaveTitle(/FinFlow has been updated/);
  await page.waitForTimeout(1_500);                                             // a loop would have reloaded by now
  expect(loads).toEqual(['/accounts', '/transfers/new']);
  expect(new URL(page.url()).pathname).toBe('/transfers/new');                  // the address stays the one asked for
  expect(scripts.filter(([, status]) => status === 404).map(([name]) => name)).toEqual([names.old, names.renamed]);
});
