// Chapter 27: npm run test:stack:renewal. Only e2e/stack/renewal.spec.js, which waits past the access token's
// lifespan (300 s in the Chapter 20 realm) to see the token renewed with the refresh token. Same stack and server
// as npm run test:stack.
import { defineConfig } from '@playwright/test';
import { stack } from './playwright.stack.config.js';

export default defineConfig({ ...stack, testIgnore: undefined, testMatch: 'renewal.spec.js', timeout: 480_000 });
