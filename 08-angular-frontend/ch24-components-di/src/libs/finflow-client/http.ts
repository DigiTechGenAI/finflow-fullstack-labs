// One HTTP exchange with the FinFlow API (Chapter 22). Never throws. JSON from the network is `unknown` here:
// decoders turn it into typed values, so nothing typed comes from the network unchecked.
import { problemFromApi } from './problems.ts';
import type { Result } from './results.ts';

export const DEFAULT_TIMEOUT_MS = 10_000;

/** A single attempt: a Result without the attempt count, and with the body still unchecked. */
export type Exchange = Result<Readonly<{ body: unknown; headers: Headers }>> extends infer R
  ? R extends { attempts: number } ? Omit<R, 'attempts'> : never : never;

export type RequestOptions = Readonly<{
  method?: 'GET' | 'POST';
  headers?: Readonly<Record<string, string>>;
  body?: unknown;
  signal?: AbortSignal | undefined;
  timeoutMs?: number;
  fetch?: typeof globalThis.fetch | undefined;
}>;

const mediaType = (response: Response): string =>
  (response.headers.get('Content-Type') ?? '').split(';')[0]?.trim().toLowerCase() ?? '';

function retryAfterSeconds(response: Response): number | null {
  const value = response.headers.get('Retry-After');
  return value !== null && /^\d{1,4}$/.test(value) ? Number(value) : null;
}

export async function request(url: string, options: RequestOptions = {}): Promise<Exchange> {
  const { method = 'GET', headers = {}, body, signal, timeoutMs = DEFAULT_TIMEOUT_MS, fetch: fetchImpl = globalThis.fetch } = options;
  if (signal?.aborted) return Object.freeze({ kind: 'cancelled' });
  const timeout = AbortSignal.timeout(timeoutMs);
  const combined = signal ? AbortSignal.any([signal, timeout]) : timeout;
  const stopped = (): 'cancelled' | 'timeout' | null => (signal?.aborted ? 'cancelled' : timeout.aborted ? 'timeout' : null);

  let response: Response;
  try {
    response = await fetchImpl(url, {
      method,
      headers: {
        Accept: 'application/json, application/problem+json',
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...headers,
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      signal: combined,
    });
  } catch {
    return Object.freeze({ kind: stopped() ?? 'network' });
  }

  const type = mediaType(response);
  let data: unknown;
  if (type === 'application/json' || type === 'application/problem+json') {
    try {
      data = await response.json() as unknown;
    } catch {
      const why = stopped();
      return Object.freeze(why ? { kind: why } : { kind: 'bad-response', status: response.status });
    }
  } else {
    await response.body?.cancel().catch(() => {});
  }

  if (response.ok) {
    return Object.freeze(type === 'application/json'
      ? { kind: 'ok', status: response.status, value: Object.freeze({ body: data, headers: response.headers }) }
      : { kind: 'bad-response', status: response.status });
  }
  if (type === 'application/problem+json' && data !== null && typeof data === 'object') {
    return Object.freeze({ kind: 'problem', status: response.status, problem: problemFromApi(data), retryAfterSeconds: retryAfterSeconds(response) });
  }
  return Object.freeze({ kind: 'http', status: response.status });
}
