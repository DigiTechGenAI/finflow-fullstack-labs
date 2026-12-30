// Records a Chromium performance trace of the dashboard rendering 500 transfers (or the number given), for the starter and the
// solution, and prints what it measured. Open the .json traces in Chrome DevTools > Performance > Load profile.
// The numbers depend on the machine: they are reported, never asserted. Usage: npm run profile [-- rows]
import { chromium } from '@playwright/test';
import { spawn } from 'node:child_process';
import { mkdirSync } from 'node:fs';

const ROWS = Number(process.argv[2] ?? 500);
const items = Array.from({ length: ROWS }, (_, i) => ({
  entryId: `e0000000-0000-4000-8000-${String(i).padStart(12, '0')}`,
  transferId: `70000000-0000-4000-8000-${String(i).padStart(12, '0')}`,
  direction: i % 2 ? 'CREDIT' : 'DEBIT',
  amount: `${(i % 90) + 10}.00`,
  currency: 'USD',
  createdAt: new Date(Date.UTC(2026, 11, 15) - i * 3_600_000).toISOString(),
  counterpartyAccountId: 'bbbbbbbb-0000-4000-8000-000000000001',
}));

mkdirSync('profile', { recursive: true });
const browser = await chromium.launch();
const results = [];
for (const [folder, port] of [['starter', 4183], ['solution', 4184]]) {
  const server = spawn(process.execPath, ['tools/serve.mjs', folder, String(port)], { stdio: 'ignore' });
  await new Promise((resolve) => setTimeout(resolve, 500));
  try {
  const page = await browser.newPage();
  await page.route('**/api/v1/accounts/*/transactions*', (route) =>
    route.fulfill({ json: { items, nextCursor: null } }));
  await page.addInitScript(() => {
    window.longTasks = [];
    new PerformanceObserver((list) => window.longTasks.push(...list.getEntries().map((e) => e.duration)))
      .observe({ type: 'longtask', buffered: true });
  });
  await browser.startTracing(page, { path: `profile/${folder}-trace.json`, screenshots: false });
  await page.goto(`http://127.0.0.1:${port}/index.html`);
  await page.waitForFunction((n) => document.querySelectorAll('tbody tr').length === n, ROWS, { timeout: 120_000 });
  const done = await page.evaluate(() => ({ at: performance.now(), longTasks: window.longTasks }));
  await browser.stopTracing();
  results.push({
    folder,
    rows: ROWS,
    'ms until all rows': Math.round(done.at),
    'long tasks': done.longTasks.length,
    'longest task ms': Math.round(Math.max(0, ...done.longTasks)),
  });
  await page.close();
  } finally {
    server.kill();
  }
}
const version = browser.version();
await browser.close();
console.table(results);
console.log(`Chromium ${version}. Traces: profile/starter-trace.json, profile/solution-trace.json`);
