// Chapter 27: npm run test:renewal. Only e2e/smoke/renewal.spec.js, which waits past the access token's lifespan
// (300 s in the Chapter 20 realm) to see the token renewed with the refresh token. Chapter 28: against the web
// container, like npm run test:smoke.
import { defineConfig } from '@playwright/test';
import { smoke } from './playwright.smoke.config.js';

export default defineConfig({ ...smoke, testIgnore: undefined, testMatch: 'renewal.spec.js', timeout: 480_000 });
