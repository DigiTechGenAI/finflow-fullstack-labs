// One HTTP exchange with the FinFlow API. Chapter 4's request(), rebuilt for the package: it never throws, and it
// tells apart the two ways a request can be stopped early.
//   { kind: 'ok', status, data, headers }              2xx with a JSON body
//   { kind: 'problem', status, problem, retryAfterSeconds }   4xx/5xx with Problem Details (Chapter 13)
//   { kind: 'http', status }                           4xx/5xx without Problem Details (a proxy's error page)
//   { kind: 'bad-response', status }                   2xx whose body is not the JSON we asked for
//   { kind: 'timeout' }                                no complete answer within timeoutMs
//   { kind: 'network' }                                no answer at all: offline, refused, reset, CORS
//   { kind: 'cancelled' }                              the caller aborted its signal: nobody wants the answer
// No retries here: retry.js decides that, because whether a retry is safe depends on the request.
import { problemFromApi } from './problems.js';

export const DEFAULT_TIMEOUT_MS = 10_000;

const mediaType = (response) => (response.headers.get('Content-Type') ?? '').split(';')[0].trim().toLowerCase();

// Retry-After is seconds or an HTTP date (RFC 9110). FinFlow sends seconds; anything else is ignored.
function retryAfterSeconds(response) {
  const value = response.headers.get('Retry-After');
  return value !== null && /^\d{1,4}$/.test(value) ? Number(value) : null;
}

/**
 * @param url      absolute URL
 * @param options  { method, headers, body (a value to send as JSON), signal (the caller's), timeoutMs, fetch }
 */
export async function request(url, { method = 'GET', headers = {}, body, signal, timeoutMs = DEFAULT_TIMEOUT_MS,
  fetch: fetchImpl = globalThis.fetch } = {}) {
  if (signal?.aborted) return Object.freeze({ kind: 'cancelled' });
  const stopped = () => (signal?.aborted ? 'cancelled' : null);
  const TIMED_OUT = Symbol('timed out');

  let response;
  try {
    // Whichever finishes first: the answer, or the timer.
    response = await Promise.race([fetchImpl(url, {
      method,
      headers: {
        Accept: 'application/json, application/problem+json',
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    }), new Promise((resolve) => setTimeout(() => resolve(TIMED_OUT), timeoutMs))]);
    if (response === TIMED_OUT) return Object.freeze({ kind: 'timeout' });
  } catch {
    // fetch rejects only when there is no HTTP response at all; an error status is not a rejection.
    return Object.freeze({ kind: stopped() ?? 'network' });
  }

  const type = mediaType(response);
  let data;
  if (type === 'application/json' || type === 'application/problem+json') {
    try {
      data = await response.json();               // the body arrives after the headers, and can be cut off too
    } catch {
      return Object.freeze({ kind: stopped() ?? 'bad-response', ...(stopped() ? {} : { status: response.status }) });
    }
  } else {
    await response.body?.cancel().catch(() => {});  // not reading it: release the connection
  }

  if (response.ok) {
    return Object.freeze(type === 'application/json'
      ? { kind: 'ok', status: response.status, data, headers: response.headers }
      : { kind: 'bad-response', status: response.status });
  }
  if (type === 'application/problem+json' && data !== null && typeof data === 'object') {
    return Object.freeze({
      kind: 'problem', status: response.status, problem: problemFromApi(data), retryAfterSeconds: retryAfterSeconds(response),
    });
  }
  return Object.freeze({ kind: 'http', status: response.status });
}
