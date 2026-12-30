// Chapter 28: npm run test:container. The shipping image itself, in Chromium and over HTTP: headers, caching,
// /config.json, the gateway's own errors, a misconfigured start. Needs Docker and the image (npm run image); starts
// and removes its own containers (e2e/container/containers.js). No Keycloak or API needed.
import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './e2e/container',
  globalSetup: './e2e/container/global-setup.js',
  reporter: [['list'], ['html', { outputFolder: 'playwright-report/container', open: 'never' }]],
  workers: 1,
  expect: { timeout: 10_000 },
  use: { ...devices['Desktop Chrome'], trace: 'retain-on-failure' },
});
