// Chapter 24: one Chromium check of the built app (npm run test:e2e builds it first). The page talks to the mock
// API over real HTTP through the same server. Chapter 28 adds the user journeys.
import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  testIgnore: 'stack/**',                 // npm run test:stack runs those, against the Compose stack
  workers: 1,                             // Chapter 26: the mock API keeps balances in memory, shared by all tests
  reporter: [['list']],
  expect: { timeout: 5000 },
  use: { ...devices['Desktop Chrome'], baseURL: 'http://127.0.0.1:4181' },
  webServer: { command: 'node tools/serve.mjs 4181', url: 'http://127.0.0.1:4181/api/v1/accounts', reuseExistingServer: false },
  projects: [
    { name: 'light', use: { colorScheme: 'light' } },
    { name: 'dark', use: { colorScheme: 'dark' } },
  ],
});
