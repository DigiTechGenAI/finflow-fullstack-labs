// Browser tests: the package compiled by tsc (dist/), loaded by Chromium through an import map (Chapter 21's statement page and
// Chapter 22's race and retry page). The solution must pass;
// the starter project shows its faults. tools/serve.mjs serves this folder over HTTP.
import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './tests/browser',
  testMatch: '**/*.spec.js',
  reporter: [['list']],
  expect: { timeout: 2000 },
  use: { ...devices['Desktop Chrome'], baseURL: 'http://127.0.0.1:4176' },
  webServer: { command: 'node tools/serve.mjs 4176', url: 'http://127.0.0.1:4176/tests/browser/statement.html', reuseExistingServer: !process.env.CI },
  projects: [
    { name: 'solution', metadata: { impl: 'solution' } },
    { name: 'starter', metadata: { impl: 'starter' } },
  ],
});
