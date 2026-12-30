// Two projects run the same tests: "solution" must pass, "starter" must fail.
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
    { name: 'solution', use: { baseURL: site('solution') } },
    { name: 'starter', use: { baseURL: site('starter') } },
  ],
});
