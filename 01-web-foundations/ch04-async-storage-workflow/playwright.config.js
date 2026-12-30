// The same tests run three times: the solution in light and dark, and the starter (which must fail).
// From Chapter 3 the pages are served over HTTP by tools/serve.mjs: browsers do not load ES modules
// from file:// pages.
import { defineConfig, devices } from '@playwright/test';

const SOLUTION = 'http://127.0.0.1:4173/';
const STARTER = 'http://127.0.0.1:4174/';

export default defineConfig({
  testDir: './tests',
  testMatch: '**/*.spec.js',
  reporter: [['list']],
  // Static pages: an element that is missing now will not appear later, so do not wait 5 s for it.
  expect: { timeout: 2000 },
  use: {
    ...devices['Desktop Chrome'],
    // The resilience tests inject the user's text-spacing styles, as a user stylesheet or extension would.
    // The page's own CSP must not block that, so tests bypass CSP; csp.spec.js turns it back on.
    bypassCSP: true,
  },
  webServer: [
    { command: 'node tools/serve.mjs solution 4173', url: `${SOLUTION}index.html`, reuseExistingServer: !process.env.CI },
    { command: 'node tools/serve.mjs starter 4174', url: `${STARTER}index.html`, reuseExistingServer: !process.env.CI },
  ],
  projects: [
    { name: 'solution-light', metadata: { folder: 'solution' }, use: { baseURL: SOLUTION, colorScheme: 'light' } },
    { name: 'solution-dark', metadata: { folder: 'solution' }, use: { baseURL: SOLUTION, colorScheme: 'dark' } },
    { name: 'starter', metadata: { folder: 'starter' }, use: { baseURL: STARTER, colorScheme: 'light' } },
  ],
});
