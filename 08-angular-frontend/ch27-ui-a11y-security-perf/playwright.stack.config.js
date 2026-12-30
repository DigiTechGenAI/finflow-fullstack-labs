// Chapter 26: npm run test:stack. One journey in Chromium against the real Chapter 20 stack (Keycloak, API,
// PostgreSQL, WireMock), which must already be running: see README. Not part of npm test.
// The stack build is served by tools/serve.mjs --stack, at http://localhost:4200 exactly (the only redirect URI the
// realm allows for finflow-web), with /api passed to the API. Not the dev server: it may reload the page while it
// optimises dependencies, and a reload throws away tokens kept in memory.
import { defineConfig, devices } from '@playwright/test';

export const stack = {
  testDir: './e2e/stack',
  testIgnore: 'renewal.spec.js',          // Chapter 27: about 6 minutes; npm run test:stack:renewal
  reporter: [['list']],
  timeout: 90_000,
  expect: { timeout: 15_000 },
  workers: 1,
  use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:4200' },
  webServer: { command: 'node tools/serve.mjs 4200 --stack', url: 'http://localhost:4200/', reuseExistingServer: false },
};

export default defineConfig(stack);
