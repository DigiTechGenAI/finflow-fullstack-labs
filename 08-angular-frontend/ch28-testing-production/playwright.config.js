// Chapter 24: one Chromium check of the built app (npm run test:e2e builds it first). The page talks to the mock
// API over real HTTP through the same server. Chapter 28: the mock build (npm run build:mock), an HTML report,
// and a trace of every failed test (npx playwright show-trace <file>).
import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  testIgnore: ['smoke/**', 'container/**', 'skew/**'],   // Chapter 28: their own configurations (README)
  workers: 1,                             // Chapter 26: the mock API keeps balances in memory, shared by all tests
  reporter: [['list'], ['html', { outputFolder: 'playwright-report/ui', open: 'never' }]],
  expect: { timeout: 5000 },
  use: { ...devices['Desktop Chrome'], baseURL: 'http://127.0.0.1:4181', trace: 'retain-on-failure' },
  webServer: { command: 'node tools/serve.mjs 4181', url: 'http://127.0.0.1:4181/api/v1/accounts', reuseExistingServer: false },
  projects: [
    { name: 'light', use: { colorScheme: 'light' } },
    { name: 'dark', use: { colorScheme: 'dark' } },
  ],
});
