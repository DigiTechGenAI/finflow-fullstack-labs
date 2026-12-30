// Chapter 28 (ADR-028): the image that ships. Three containers from the one image, configured differently
// (containers.js): what the server sends, what it caches, what it says when the API is down or slow, and what the
// app does with a good and with a bad configuration.
import { readdirSync } from 'node:fs';
import { test, expect } from '@playwright/test';
import { CONTAINERS, IMAGE, docker, nameOf } from './containers.js';

const url = (key, path) => `http://127.0.0.1:${CONTAINERS[key].port}${path}`;
const csp = (keycloak) => "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
  + `connect-src 'self' ${keycloak}; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'; `
  + "require-trusted-types-for 'script'; trusted-types angular";
const SHIPPED = readdirSync('dist/finflow-web/browser').toSorted();

test('one image, configured twice: same image ID, different /config.json and CSP (AC1)', async ({ request }) => {
  expect(docker('inspect', '--format', '{{.Image}}', nameOf('slow'))).toBe(docker('inspect', '--format', '{{.Image}}', nameOf('staging')));
  const [slow, staging] = await Promise.all([request.get(url('slow', '/config.json')), request.get(url('staging', '/config.json'))]);
  expect(await slow.json()).toEqual({
    version: '28.0.0', apiBaseUrl: 'http://127.0.0.1:4290', appOrigin: 'http://127.0.0.1:4290', timeZone: 'America/New_York',
    oidc: { authority: 'http://localhost:8180/realms/finflow', clientId: 'finflow-web' },
  });
  expect(await staging.json()).toEqual({
    version: '28.0.0', apiBaseUrl: 'http://127.0.0.1:4291', appOrigin: 'http://127.0.0.1:4291', timeZone: 'Europe/Berlin',
    oidc: { authority: 'https://login.staging.finflow.test/realms/finflow-staging', clientId: 'finflow-web' },
  });
  expect(slow.headers()['content-security-policy']).toBe(csp('http://localhost:8180'));
  expect(staging.headers()['content-security-policy']).toBe(csp('https://login.staging.finflow.test'));
});

test('the image holds exactly the build that was checked, served by a non-root user', () => {
  const inImage = docker('run', '--rm', '--entrypoint', 'ls', IMAGE, '/usr/share/finflow/html').split(/\s+/).toSorted();
  expect(inImage).toEqual(SHIPPED);
  expect(docker('exec', nameOf('slow'), 'id', '-u')).toBe('101');
});

test('caching: pages and /config.json are checked every time, hashed files are kept, a missing file is a 404', async ({ request }) => {
  const cacheOf = async (path) => {
    const response = await request.get(url('slow', path));
    return [response.status(), response.headers()['cache-control'] ?? null];
  };
  expect(await cacheOf('/')).toEqual([200, 'no-cache']);
  expect(await cacheOf('/accounts/aaaaaaaa-0000-4000-8000-000000000001')).toEqual([200, 'no-cache']);
  expect(await cacheOf('/config.json')).toEqual([200, 'no-store']);
  const hashed = SHIPPED.filter((f) => /^(main|chunk|styles)-.+\.(js|css)$/.test(f));
  expect(hashed.length).toBeGreaterThanOrEqual(5);                               // main, styles, three lazy chunks
  for (const file of hashed) expect([file, ...await cacheOf(`/${file}`)]).toEqual([file, 200, 'public, max-age=31536000, immutable']);
  expect(await cacheOf('/favicon.ico')).toEqual([200, 'no-cache']);
  expect(await cacheOf('/chunk-FROMOLDDEPLOY.js')).toEqual([404, null]);        // never index.html, never kept a year
});

test('every file of the app carries the security headers of ADR-027', async ({ request }) => {
  const main = SHIPPED.find((f) => /^main-.+\.js$/.test(f));
  for (const path of ['/', '/transfers/new', `/${main}`, '/config.json', '/chunk-FROMOLDDEPLOY.js']) {
    const headers = (await request.get(url('slow', path))).headers();
    expect([path, headers['content-security-policy'], headers['referrer-policy'], headers['x-content-type-options']])
      .toEqual([path, csp('http://localhost:8180'), 'no-referrer', 'nosniff']);
  }
});

test('scenario 10: the API cannot be reached - a 502 Problem, not an HTML page', async ({ request }) => {
  for (const response of [
    await request.get(url('staging', '/api/v1/accounts')),
    await request.post(url('staging', '/api/v1/transfers'), { data: {}, headers: { 'Idempotency-Key': crypto.randomUUID() } }),
  ]) {
    expect([response.status(), response.headers()['content-type'], response.headers()['cache-control']])
      .toEqual([502, 'application/problem+json', 'no-store']);
    expect(await response.json()).toEqual({ type: 'https://finflow.example/problems/gateway-unreachable', title: 'The FinFlow API could not be reached', status: 502 });
  }
});

test('scenario 10: the API is too slow - a 504 Problem in time, and the request is never sent twice', async ({ request }) => {
  const key = crypto.randomUUID();
  const started = Date.now();
  const response = await request.post(url('slow', '/api/v1/transfers'), { data: { amount: '1.00' }, headers: { 'Idempotency-Key': key } });
  const waited = Date.now() - started;
  expect([response.status(), response.headers()['content-type']]).toEqual([504, 'application/problem+json']);
  expect((await response.json()).type).toBe('https://finflow.example/problems/gateway-timeout');
  expect(waited).toBeLessThan(2_500);                                            // the 1 s read timeout, not the API's 3 s
  await new Promise((r) => setTimeout(r, 3_000));                                // long enough for any resend to arrive
  const received = await (await request.get('http://127.0.0.1:4299/__received')).json();
  expect(received.filter((r) => r.idempotencyKey === key)).toEqual([{ method: 'POST', url: '/api/v1/transfers', idempotencyKey: key }]);
});

test('an API name with an address that does not work (IPv6 from a container): every request still gets through', async ({ request }) => {
  // host.docker.internal resolves to an IPv4 and an IPv6 address; nginx takes turns. Without proxy_next_upstream error,
  // every other request was a 502 (found by the stack journeys).
  const statuses = [];
  for (let i = 0; i < 8; i++) statuses.push((await request.get(url('slow', '/api/fast'))).status());
  expect(statuses).toEqual(Array(8).fill(200));
});

test('the shipping build starts from /config.json, under the CSP, without the simulation', async ({ page }) => {
  const violations = [];
  await page.exposeFunction('reportViolation', (text) => violations.push(text));
  await page.addInitScript(() => document.addEventListener('securitypolicyviolation', (e) => globalThis.reportViolation(`${e.violatedDirective} ${e.blockedURI}`)));
  const requested = [];
  page.on('request', (r) => requested.push(new URL(r.url()).pathname));
  await page.goto(url('slow', '/accounts'));
  // Real sign-in only: without a session the guards send the visitor to the signed-out page (no simulated Asha).
  await expect(page.getByRole('heading', { level: 1, name: 'You are signed out' })).toBeVisible();
  await expect(page.getByText('Version 28.0.0')).toBeVisible();
  expect(requested.filter((p) => p === '/config.json')).toHaveLength(1);
  expect(requested.filter((p) => p.startsWith('/api/'))).toEqual([]);
  expect(violations).toEqual([]);
});

test('a wrong setting: the page says FinFlow could not start, and which setting (AC3)', async ({ page }) => {
  page.on('console', () => undefined);
  await page.goto(url('misconfigured', '/accounts'));
  await expect(page.getByRole('heading', { level: 1, name: 'FinFlow could not start' })).toBeVisible();
  await expect(page.getByText('This copy of FinFlow is not configured correctly.', { exact: false })).toBeVisible();
  await expect(page.getByText('Configuration problem: "timeZone" is not an IANA time zone: Mars/Olympus_Mons.')).toBeVisible();
  await expect(page).toHaveTitle('FinFlow could not start');
});
