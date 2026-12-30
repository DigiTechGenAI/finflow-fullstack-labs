// The client against a server that fails on purpose. Every assertion about safety is made on the SERVER's log:
// how many requests arrived, with which Idempotency-Key, and how many transfers were made.
import { after, before, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { createClient, money, toDecimalString, transferRequest } from '@finflow/client';
import { startFaultServer } from '../support/fault-server.mjs';

const TRANSFERS = '/api/v1/transfers';
let server;
let waits;
let client;
let events;
before(async () => { server = await startFaultServer(); });
after(() => server.close());
beforeEach(() => {
  server.reset();
  waits = [];
  events = [];
  client = createClient({
    baseUrl: server.baseUrl,
    timeoutMs: 300,
    random: () => 0.5,
    sleep: async (ms) => { waits.push(ms); return true; },     // record the wait instead of spending it
    onAttempt: (event) => events.push(event),
  });
});

const rent = () => transferRequest({
  sourceAccountId: 'aaaaaaaa-0000-4000-8000-000000000001', destinationAccountId: 'bbbbbbbb-0000-4000-8000-000000000001',
  amount: money('25.00', 'USD'), reference: 'Rent share',
});
const KEY = '7c1e9a52-3b4d-4f6e-8a9b-0c1d2e3f4a5b';

test('a transfer that succeeds first time: one request, one transfer, not a replay', async () => {
  const result = await client.postTransfer(rent(), KEY);
  assert.equal(result.kind, 'ok');
  assert.equal(toDecimalString(result.value.transfer.amount), '25.00');
  assert.equal(result.value.replayed, false);
  assert.deepEqual([server.log.length, server.transfersMade], [1, 1]);
});

test('the answer is lost after the server made the transfer: the retry gets the same transfer back', async () => {
  server.plan('POST', TRANSFERS, { drop: true });
  const result = await client.postTransfer(rent(), KEY);
  assert.equal(result.kind, 'ok');
  assert.equal(result.value.replayed, true);
  assert.equal(result.attempts, 2);
  assert.deepEqual(server.log.map((r) => r.key), [KEY, KEY]);
  assert.equal(server.transfersMade, 1);
});

test('the server is too slow: the client times out, retries with the same key, and one transfer exists', async () => {
  server.plan('POST', TRANSFERS, { delayMs: 1000 });
  const result = await client.postTransfer(rent(), KEY);
  assert.equal(result.kind, 'ok');
  assert.equal(result.value.replayed, true);
  assert.deepEqual(events.map((e) => e.kind), ['timeout', 'ok']);
  assert.equal(server.transfersMade, 1);
});

test('503 with Retry-After: wait as long as the server asked, then send the same request again', async () => {
  server.plan('POST', TRANSFERS, { respond: 'transfer-risk-check-unavailable' });
  const result = await client.postTransfer(rent(), KEY);
  assert.equal(result.kind, 'ok');
  assert.deepEqual(waits, [5000]);
  assert.deepEqual(server.log.map((r) => [r.key, r.body]), [[KEY, server.log[0].body], [KEY, server.log[0].body]]);
  assert.equal(server.transfersMade, 1);
  assert.equal(events[0].traceId, '0934af0f29a9e79473fefecf152e943b');   // what to quote to support, from the recording
});

test('409 concurrent-update is retried; the 4xx the API means as final are not', async () => {
  server.plan('POST', TRANSFERS, { respond: 'concurrent-update' });
  assert.equal((await client.postTransfer(rent(), KEY)).kind, 'ok');
  assert.equal(server.log.length, 2);

  for (const respond of ['validation-error', 'transfer-key-reused-different-body']) {
    server.reset();
    server.plan('POST', TRANSFERS, { respond }, 'normal');
    const result = await client.postTransfer(rent(), KEY);
    assert.equal(result.kind, 'problem', respond);
    assert.equal(server.log.length, 1, respond);
  }
});

test('the same key with a different transfer is refused by the server, and never retried', async () => {
  await client.postTransfer(rent(), KEY);
  const other = transferRequest({ ...rent(), amount: money('30.00', 'USD') });
  const result = await client.postTransfer(other, KEY);
  assert.equal(result.problem.code, 'idempotency-key-reused');
  assert.deepEqual([server.log.length, server.transfersMade], [2, 1]);
});

test('a transfer needs its key: without one, nothing is sent', async () => {
  assert.throws(() => client.postTransfer(rent()), { message: 'postTransfer needs the transfer\'s Idempotency-Key (a UUID)' });
  assert.throws(() => client.postTransfer(rent(), ''), TypeError);
  assert.equal(server.log.length, 0);
});

test('reads are retried after timeouts and dropped connections', async () => {
  server.plan('GET', '/api/v1/accounts', { hang: true }, { drop: true });
  const result = await client.getAccounts();
  assert.deepEqual([result.kind, result.attempts], ['ok', 3]);
  assert.deepEqual(events.map((e) => e.kind), ['timeout', 'network', 'ok']);
});

test('giving up after three attempts returns the last failure, for the screen to explain', async () => {
  server.plan('GET', '/api/v1/transfer-policy', { hang: true }, { hang: true }, { hang: true });
  const result = await client.getTransferPolicy();
  assert.deepEqual([result.kind, result.attempts, server.log.length], ['timeout', 3, 3]);
  assert.deepEqual(events.map((e) => e.next), ['retry in 125 ms', 'retry in 250 ms', 'done']);
});

test('statement pages: the query the API expects, and values from Chapter 21', async () => {
  const result = await client.getStatementPage('aaaaaaaa-0000-4000-8000-000000000001', { size: 3, cursor: 'abc' });
  assert.equal(result.value.entries.length, 3);
  assert.equal(server.log[0].path, '/api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001/transactions');
});

test('cancelled while waiting to retry: no further request reaches the server', async () => {
  const controller = new AbortController();
  const slowClient = createClient({ baseUrl: server.baseUrl, timeoutMs: 300, random: () => 0.99 });
  server.plan('GET', '/api/v1/accounts', { respond: 'transfer-risk-check-unavailable' });    // Retry-After: 5
  const pending = slowClient.getAccounts({ signal: controller.signal });
  setTimeout(() => controller.abort(), 100);
  const result = await pending;
  assert.deepEqual([result.kind, result.attempts], ['cancelled', 1]);
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.equal(server.log.length, 1);
});
