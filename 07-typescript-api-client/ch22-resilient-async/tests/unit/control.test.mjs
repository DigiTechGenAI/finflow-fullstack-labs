import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { createClient, createLatest, exclusive, money, transferRequest } from '@finflow/client';
import { startFaultServer } from '../support/fault-server.mjs';

let server;
before(async () => { server = await startFaultServer(); });
after(() => server.close());

test('latest wins: starting a new load aborts the previous one\'s signal', async () => {
  const run = createLatest();
  const signals = [];
  run((signal) => signals.push(signal));
  run((signal) => signals.push(signal));
  assert.deepEqual(signals.map((s) => s.aborted), [true, false]);
});

test('latest wins against a real server: the slow, older answer is cancelled, not shown', async () => {
  server.reset();
  server.plan('GET', '/api/v1/accounts/old/transactions', { delayMs: 400 });
  const client = createClient({ baseUrl: server.baseUrl });
  const load = createLatest();
  const older = load((signal) => client.getStatementPage('old', { signal }));
  const newer = load((signal) => client.getStatementPage('new', { signal }));
  assert.deepEqual([(await newer).kind, (await older).kind], ['ok', 'cancelled']);
});

test('one at a time: a double click sends one transfer', async () => {
  server.reset();
  server.plan('POST', '/api/v1/transfers', { delayMs: 100 });
  const client = createClient({ baseUrl: server.baseUrl });
  const key = crypto.randomUUID();
  const body = transferRequest({ sourceAccountId: 'a', destinationAccountId: 'b', amount: money('1.00', 'USD') });
  const send = exclusive(() => client.postTransfer(body, key));
  const [first, second] = await Promise.all([send(), send()]);
  assert.equal(first, second);
  assert.equal(server.log.length, 1);
  assert.equal((await send()).value.replayed, true);       // finished: the next call sends again (same key, so a replay)
});

test('one at a time: a failure reaches the caller once, and nothing is left unhandled', async () => {
  // node:test fails the running test on an unhandled rejection, so passing proves there is none.
  const send = exclusive(async () => { throw new Error('refused'); });
  await assert.rejects(send(), { message: 'refused' });
  await new Promise((resolve) => setTimeout(resolve, 20));
  await assert.rejects(send(), { message: 'refused' });     // and the guard was released
});
