// Chapter 28: npm run test:skew (after npm run build:mock; npm test runs it). Deployment skew in Chromium: the mock
// build, served from a folder the test swaps while a page is open (e2e/skew/deployments.js).
import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './e2e/skew',
  reporter: [['list'], ['html', { outputFolder: 'playwright-report/skew', open: 'never' }]],
  workers: 1,
  expect: { timeout: 10_000 },
  use: { ...devices['Desktop Chrome'], baseURL: 'http://127.0.0.1:4183', trace: 'retain-on-failure' },
  webServer: { command: 'node tools/serve.mjs 4183 --root test-results/skew/live', url: 'http://127.0.0.1:4183/api/v1/accounts', reuseExistingServer: false },
});
