// Chapter 28: npm run test:smoke. The @smoke journeys (e2e/smoke) in Chromium against the web container
// (docker compose up -d, http://localhost:4200) in front of the real Chapter 20 stack. Both must already be running:
// see README. Not part of npm test. The renewal journey (about 6 minutes) runs with npm run test:renewal.
import { defineConfig, devices } from '@playwright/test';

export const smoke = {
  testDir: './e2e/smoke',
  testIgnore: 'renewal.spec.js',
  reporter: [['list'], ['html', { outputFolder: 'playwright-report/smoke', open: 'never' }]],
  timeout: 90_000,
  expect: { timeout: 15_000 },
  workers: 1,                                       // one Asha, one balance: the journeys run one after another
  use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:4200', trace: 'retain-on-failure' },
};

export default defineConfig(smoke);
