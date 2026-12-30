// The retry policy without a network: attempts are scripted, time is a fake clock, sleeping records the delay.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DEFAULT_RETRY, delayBefore, isTransient, withRetry } from '@finflow/client';

const ok = { kind: 'ok', status: 200 };
const problem = (status, code, retryAfterSeconds = null) => ({ kind: 'problem', status, problem: { code, traceId: 'a'.repeat(32) }, retryAfterSeconds });

function harness(results, { now = 0 } = {}) {
  const clock = { now };
  const delays = [];
  const calls = [];
  return {
    clock, delays, calls,
    attempt: async (n) => { calls.push(n); return results[Math.min(n, results.length) - 1]; },
    options: { now: () => clock.now, random: () => 0.5, sleep: async (ms) => { delays.push(ms); clock.now += ms; return true; } },
  };
}

test('which outcomes are worth repeating', () => {
  const transient = [{ kind: 'timeout' }, { kind: 'network' }, problem(503, 'risk-check-unavailable'), problem(409, 'concurrent-update'),
    { kind: 'http', status: 503 }];
  const final = [ok, { kind: 'cancelled' }, { kind: 'bad-response', status: 200 }, problem(400, 'validation-error'),
    problem(401, 'authentication-required'), problem(404, 'not-found'), problem(422, 'idempotency-key-reused'),
    problem(422, 'insufficient-funds'), problem(409, 'some-other-conflict'), { kind: 'http', status: 502 }, problem(500, null)];
  assert.deepEqual(transient.map(isTransient), transient.map(() => true));
  assert.deepEqual(final.map(isTransient), final.map(() => false));
});

test('full jitter: a random wait under a cap that doubles, up to maxDelayMs', () => {
  const timeout = { kind: 'timeout' };
  assert.equal(delayBefore(2, timeout, DEFAULT_RETRY, () => 0), 0);
  assert.equal(delayBefore(2, timeout, DEFAULT_RETRY, () => 0.999), 249);
  assert.equal(delayBefore(3, timeout, DEFAULT_RETRY, () => 0.999), 499);
  assert.equal(delayBefore(20, timeout, DEFAULT_RETRY, () => 0.999), 3996);     // capped at 4 000
});

test('the server\'s Retry-After wins over the backoff', () => {
  assert.equal(delayBefore(2, problem(503, 'risk-check-unavailable', 5), DEFAULT_RETRY, () => 0), 5000);
});

test('stops at the first success', async () => {
  const h = harness([{ kind: 'timeout' }, ok]);
  const result = await withRetry(h.attempt, { repeatable: true, ...h.options });
  assert.equal(result.kind, 'ok');
  assert.equal(result.attempts, 2);
  assert.equal(h.calls.length, 2);
});

test('a request that is not repeatable is sent once, whatever happens', async () => {
  const h = harness([{ kind: 'timeout' }, ok]);
  const result = await withRetry(h.attempt, { repeatable: false, ...h.options });
  assert.deepEqual([result.kind, result.attempts, h.calls.length], ['timeout', 1, 1]);
});

test('repeatable must be stated: the policy never guesses', async () => {
  await assert.rejects(withRetry(async () => ok, {}), { message: 'withRetry needs repeatable: true or false' });
});

test('a final failure is returned at once', async () => {
  const h = harness([problem(422, 'idempotency-key-reused'), ok]);
  const result = await withRetry(h.attempt, { repeatable: true, ...h.options });
  assert.deepEqual([result.status, result.attempts, h.delays.length], [422, 1, 0]);
});

test('at most maxAttempts, then the last result', async () => {
  const h = harness([{ kind: 'network' }]);
  const result = await withRetry(h.attempt, { repeatable: true, ...h.options });
  assert.deepEqual([result.kind, result.attempts], ['network', 3]);
  assert.deepEqual(h.delays, [125, 250]);
});

test('a Retry-After that would pass the deadline ends the retries instead of keeping the user waiting', async () => {
  const h = harness([problem(503, 'risk-check-unavailable', 30), ok]);
  const result = await withRetry(h.attempt, { repeatable: true, ...h.options });
  assert.deepEqual([result.status, result.attempts, h.delays.length], [503, 1, 0]);
});

test('time spent in attempts counts against the deadline', async () => {
  const h = harness([{ kind: 'timeout' }]);
  const slow = async (n) => { h.clock.now += 10_000; return h.attempt(n); };   // each attempt takes 10 s
  const result = await withRetry(slow, { repeatable: true, ...h.options });
  // Attempt 1 ends at 10 s: a 125 ms wait still ends inside 15 s. Attempt 2 ends at 20.1 s: no more waiting.
  assert.equal(result.attempts, 2);
  assert.deepEqual(h.delays, [125]);
});

test('every attempt is reported, with what happens next', async () => {
  const h = harness([problem(503, 'risk-check-unavailable', 1), ok]);
  const events = [];
  await withRetry(h.attempt, { repeatable: true, ...h.options, onAttempt: (e) => events.push(e) });
  assert.deepEqual(events.map((e) => ({ ...e })), [
    { attempt: 1, kind: 'problem', status: 503, traceId: 'a'.repeat(32), next: 'retry in 1000 ms' },
    { attempt: 2, kind: 'ok', status: 200, traceId: null, next: 'done' },
  ]);
});

test('cancelling during the wait stops at once and sends nothing more', async () => {
  const controller = new AbortController();
  const calls = [];
  const pending = withRetry(async (n) => { calls.push(n); return { kind: 'timeout' }; },
    { repeatable: true, signal: controller.signal, policy: { ...DEFAULT_RETRY, baseDelayMs: 60_000, maxDelayMs: 60_000, deadlineMs: 600_000 }, random: () => 0.9 });
  setTimeout(() => controller.abort(), 20);
  const started = Date.now();
  const result = await pending;
  assert.deepEqual([result.kind, result.attempts, calls.length], ['cancelled', 1, 1]);
  assert.ok(Date.now() - started < 1000);
});
