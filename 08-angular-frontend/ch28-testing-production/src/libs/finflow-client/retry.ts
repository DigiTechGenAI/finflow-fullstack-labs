// When to send a request again, and how long to wait first. ADR-022 (Chapter 22).
import type { Exchange } from './http.ts';

export type RetryPolicy = Readonly<{ maxAttempts: number; baseDelayMs: number; maxDelayMs: number; deadlineMs: number }>;

export const DEFAULT_RETRY: RetryPolicy = Object.freeze({ maxAttempts: 3, baseDelayMs: 250, maxDelayMs: 4_000, deadlineMs: 15_000 });

/** Anything with a kind, as produced by request(): the policy looks at outcomes, never at bodies. */
type Outcome = Exchange | Readonly<{ kind: Exchange['kind']; status?: number | null; retryAfterSeconds?: number | null; problem?: Readonly<{ code: string; traceId: string | null }> }>;

export type AttemptEvent = Readonly<{ attempt: number; kind: Exchange['kind']; status: number | null; traceId: string | null; next: string }>;

export type RetryOptions = Readonly<{
  repeatable: boolean;
  signal?: AbortSignal | undefined;
  policy?: RetryPolicy | undefined;
  sleep?: ((ms: number, signal?: AbortSignal) => Promise<boolean>) | undefined;
  now?: (() => number) | undefined;
  random?: (() => number) | undefined;
  onAttempt?: ((event: AttemptEvent) => void) | undefined;
}>;

export function isTransient(result: Outcome): boolean {
  switch (result.kind) {
    case 'timeout':
    case 'network':
      return true;
    case 'problem':
      return result.status === 503 || (result.status === 409 && result.problem?.code === 'concurrent-update');
    case 'http':
      return result.status === 503;
    case 'ok':
    case 'bad-response':
    case 'cancelled':
      return false;
  }
}

export function delayBefore(next: number, result: Outcome, policy: RetryPolicy = DEFAULT_RETRY, random: () => number = Math.random): number {
  const retryAfter = 'retryAfterSeconds' in result ? result.retryAfterSeconds : null;
  if (retryAfter != null) return retryAfter * 1000;
  const cap = Math.min(policy.maxDelayMs, policy.baseDelayMs * 2 ** (next - 2));
  return Math.floor(random() * cap);
}

/** Resolves true after ms, or false as soon as the signal is aborted. Never rejects. */
export function sleep(ms: number, signal?: AbortSignal): Promise<boolean> {
  if (signal?.aborted) return Promise.resolve(false);
  return new Promise((resolve) => {
    const done = (completed: boolean): void => {
      clearTimeout(timer);
      signal?.removeEventListener('abort', onAbort);
      resolve(completed);
    };
    const onAbort = (): void => done(false);
    const timer = setTimeout(() => done(true), ms);
    signal?.addEventListener('abort', onAbort, { once: true });
  });
}

/** Runs attempt(n) until it succeeds, fails for good, runs out of attempts or would pass the deadline. */
export async function withRetry<R extends Outcome>(attempt: (n: number) => Promise<R>, options: RetryOptions):
  Promise<(R & Readonly<{ attempts: number }>) | Readonly<{ kind: 'cancelled'; attempts: number }>> {
  const { repeatable, signal, policy = DEFAULT_RETRY, sleep: wait = sleep, now = Date.now, random = Math.random, onAttempt = () => {} } = options;
  if (typeof repeatable !== 'boolean') throw new TypeError('withRetry needs repeatable: true or false');
  const started = now();
  for (let n = 1; ; n += 1) {
    const result = await attempt(n);
    const retry = repeatable && isTransient(result) && n < policy.maxAttempts && !signal?.aborted;
    const delayMs = retry ? delayBefore(n + 1, result, policy, random) : 0;
    const withinDeadline = retry && now() + delayMs - started <= policy.deadlineMs;
    onAttempt(Object.freeze({
      attempt: n, kind: result.kind, status: ('status' in result ? result.status : null) ?? null,
      traceId: ('problem' in result ? result.problem?.traceId : null) ?? null,
      next: withinDeadline ? `retry in ${delayMs} ms` : retry ? 'give up: deadline' : 'done',
    }));
    if (!withinDeadline) return Object.freeze(Object.assign({}, result, { attempts: n }));  // R & { attempts }
    if (!(await wait(delayMs, signal))) return Object.freeze({ kind: 'cancelled', attempts: n });
  }
}
