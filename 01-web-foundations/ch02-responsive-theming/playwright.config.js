// The same tests run three times: the solution in light and dark, and the starter (which must fail).
// Pages are opened from disk (file://). Chapter 3 adds a local server, because browsers do not load ES modules from file:// pages.
import { defineConfig, devices } from '@playwright/test';
import { pathToFileURL } from 'node:url';
import path from 'node:path';

const site = (folder) => pathToFileURL(path.resolve(folder) + path.sep).href;

export default defineConfig({
  testDir: './tests',
  reporter: [['list']],
  // Static pages: an element that is missing now will not appear later, so do not wait 5 s for it.
  expect: { timeout: 2000 },
  use: { ...devices['Desktop Chrome'] },
  projects: [
    { name: 'solution-light', use: { baseURL: site('solution'), colorScheme: 'light' } },
    { name: 'solution-dark', use: { baseURL: site('solution'), colorScheme: 'dark' } },
    { name: 'starter', use: { baseURL: site('starter'), colorScheme: 'light' } },
  ],
});
