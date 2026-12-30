// When to send a request again, and how long to wait first. ADR-022.
//
// Retrying is safe only if the request can be repeated without repeating its effect: a GET, or a transfer sent
// again with the SAME Idempotency-Key (the API then returns the first result instead of making a second transfer).
// The caller says which by passing `repeatable`; this module never guesses from the method.

/** Defaults are this book's choices for an interactive screen, not industry rules: see the chapter, 22.4. */
export const DEFAULT_RETRY = Object.freeze({
  maxAttempts: 3,          // the first try and two retries
  baseDelayMs: 250,        // backoff before the 2nd attempt is up to 250 ms, before the 3rd up to 500 ms, ...
  maxDelayMs: 4_000,       // no single wait longer than this, unless the server's Retry-After asks for longer
  deadlineMs: 15_000,      // never wait past this, measured from the first attempt; then report the last result
});

/**
 * Outcomes that may succeed if repeated. Everything else is final: a 4xx means the request itself is wrong,
 * and sending it again sends the same mistake. 409 concurrent-update is the one 4xx FinFlow asks clients to retry.
 */
export function isTransient(result) {
  switch (result.kind) {
    case 'timeout':
    case 'network':
      return true;
    case 'problem':
      return result.status === 503 || (result.status === 409 && result.problem.code === 'concurrent-update');
    case 'http':
      return result.status === 503;
    default:
      return false;
  }
}

/**
 * The wait before attempt `next` (2, 3, ...). The server's Retry-After wins when it gave one; otherwise
 * "full jitter": a random wait between 0 and the exponential cap, so that a thousand clients that failed together
 * do not all come back in the same millisecond.
 */
export function delayBefore(next, result, policy = DEFAULT_RETRY, random = Math.random) {
  if (result.retryAfterSeconds != null) return result.retryAfterSeconds * 1000;
  const cap = Math.min(policy.maxDelayMs, policy.baseDelayMs * 2 ** (next - 2));
  return Math.floor(random() * cap);
}

/** Resolves true after ms, or false as soon as the signal is aborted. Never rejects. */
export function sleep(ms, signal) {
  if (signal?.aborted) return Promise.resolve(false);
  return new Promise((resolve) => {
    const done = (completed) => {
      clearTimeout(timer);
      signal?.removeEventListener('abort', onAbort);
      resolve(completed);
    };
    const onAbort = () => done(false);
    const timer = setTimeout(() => done(true), ms);
    signal?.addEventListener('abort', onAbort, { once: true });
  });
}

/**
 * Runs attempt(n) until it succeeds, fails for good, runs out of attempts or would pass the deadline.
 * Returns the last result with `attempts` added. Never throws (unless attempt itself throws, which is a bug).
 *
 * @param attempt  async (attemptNumber) => result, as returned by http.request()
 * @param options  { repeatable, signal, policy, sleep, now, random, onAttempt }
 */
export async function withRetry(attempt, {
  repeatable, signal, policy = DEFAULT_RETRY, sleep: wait = sleep, now = Date.now, random = Math.random, onAttempt = () => {},
} = {}) {
  if (typeof repeatable !== 'boolean') throw new TypeError('withRetry needs repeatable: true or false');
  const started = now();
  for (let n = 1; ; n += 1) {
    const result = await attempt(n);
    const retry = repeatable && isTransient(result) && n < policy.maxAttempts && !signal?.aborted;
    const delayMs = retry ? delayBefore(n + 1, result, policy, random) : null;
    const withinDeadline = retry && now() + delayMs - started <= policy.deadlineMs;
    onAttempt(Object.freeze({
      attempt: n, kind: result.kind, status: result.status ?? null, traceId: result.problem?.traceId ?? null,
      next: withinDeadline ? `retry in ${delayMs} ms` : retry ? 'give up: deadline' : 'done',
    }));
    if (!withinDeadline) return Object.freeze({ ...result, attempts: n });
    if (!(await wait(delayMs, signal))) return Object.freeze({ kind: 'cancelled', attempts: n });
  }
}
