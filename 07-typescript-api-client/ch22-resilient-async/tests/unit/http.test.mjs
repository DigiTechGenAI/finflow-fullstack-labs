// request() is internal (index.js does not export it); these tests reach it through createClient with
// retries turned off, which is how every caller uses it.
import { after, before, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { createClient } from '@finflow/client';
import { startFaultServer } from '../support/fault-server.mjs';

const NO_RETRY = { maxAttempts: 1, baseDelayMs: 0, maxDelayMs: 0, deadlineMs: 0 };
let server;
let client;
before(async () => { server = await startFaultServer(); });
after(() => server.close());
beforeEach(() => {
  server.reset();
  client = createClient({ baseUrl: server.baseUrl, timeoutMs: 300, retry: NO_RETRY });
});

test('a 2xx JSON answer becomes package values', async () => {
  const result = await client.getAccounts();
  assert.equal(result.kind, 'ok');
  assert.equal(result.value[0].accountNumber, 'FF00ASHA0001');
  assert.equal(result.value[0].balance.minor, 9750n);
  assert.ok(Object.isFrozen(result) && Object.isFrozen(result.value[0].balance));
});

test('Problem Details with Retry-After, as recorded from the API', async () => {
  server.plan('GET', '/api/v1/accounts', { respond: 'transfer-risk-check-unavailable' });
  const result = await client.getAccounts();
  assert.equal(result.kind, 'problem');
  assert.equal(result.status, 503);
  assert.equal(result.problem.code, 'risk-check-unavailable');
  assert.equal(result.retryAfterSeconds, 5);
});

test('an error page from a proxy is "http", not a crash', async () => {
  server.plan('GET', '/api/v1/accounts', { status: 502, contentType: 'text/html', text: '<h1>Bad Gateway</h1>' });
  assert.deepEqual({ ...(await client.getAccounts()) }, { kind: 'http', status: 502, attempts: 1 });
});

test('a 200 that is not our JSON is "bad-response"', async () => {
  server.plan('GET', '/api/v1/accounts',
    { status: 200, contentType: 'text/html', text: '<html>Sign in</html>' },
    { status: 200, contentType: 'application/json', text: '{"unexpected": true}' });
  assert.equal((await client.getAccounts()).kind, 'bad-response');
  assert.equal((await client.getAccounts()).kind, 'bad-response');   // JSON, but not a list of accounts
});

test('no answer in time is "timeout", and the connection is closed, not left waiting', async () => {
  server.plan('GET', '/api/v1/accounts', { hang: true });
  const started = Date.now();
  const result = await client.getAccounts();
  assert.equal(result.kind, 'timeout');
  assert.ok(Date.now() - started < 2000);
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.equal(server.log[0].clientClosed, true);
});

test('a body cut off half way is a timeout too: the headers alone are not an answer', async () => {
  server.plan('GET', '/api/v1/accounts', { slowBody: true });
  assert.equal((await client.getAccounts()).kind, 'timeout');
});

test('a dropped connection is "network"', async () => {
  server.plan('GET', '/api/v1/accounts', { drop: true });
  assert.equal((await client.getAccounts()).kind, 'network');
});

test('a refused connection is "network"', async () => {
  const gone = await startFaultServer();
  await gone.close();
  const result = await createClient({ baseUrl: gone.baseUrl, retry: NO_RETRY }).getAccounts();
  assert.equal(result.kind, 'network');
});

test('the caller cancelling is "cancelled", never "timeout", and the server sees the connection close', async () => {
  server.plan('GET', '/api/v1/accounts', { hang: true });
  const controller = new AbortController();
  const pending = client.getAccounts({ signal: controller.signal });
  setTimeout(() => controller.abort(), 50);
  assert.equal((await pending).kind, 'cancelled');
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.equal(server.log[0].clientClosed, true);
});

test('an already-cancelled signal sends nothing', async () => {
  assert.equal((await client.getAccounts({ signal: AbortSignal.abort() })).kind, 'cancelled');
  assert.equal(server.log.length, 0);
});
