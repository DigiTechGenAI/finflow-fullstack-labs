// Every call to the FinFlow API goes through request(). It never throws: it returns one of these results,
// so each caller has to decide what the user sees in every case.
//   { kind: 'ok', status, data, headers }      2xx with a JSON body
//   { kind: 'problem', status, problem, retryAfter }   4xx/5xx with a Problem Details body (Chapter 13)
//   { kind: 'http', status }                   4xx/5xx without Problem Details (a proxy's error page, say)
//   { kind: 'bad-response', status }           2xx whose body is not the JSON we asked for
//   { kind: 'timeout' }                        no answer within TIMEOUT_MS
//   { kind: 'network' }                        no answer at all: offline, DNS, refused, CORS, CSP
// No retries here: whether a retry is safe depends on the request (Chapter 22 covers retry policies).

export const TIMEOUT_MS = 10_000;

const mediaType = (response) => (response.headers.get('Content-Type') ?? '').split(';')[0].trim().toLowerCase();

export async function request(url, { method = 'GET', headers = {}, body, timeoutMs = TIMEOUT_MS } = {}) {
  let response;
  try {
    response = await fetch(url, {
      method,
      headers: {
        Accept: 'application/json, application/problem+json',
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(timeoutMs),
    });
  } catch (error) {
    // fetch() rejects only when there is no HTTP response at all. An error status is not a rejection.
    return { kind: error.name === 'TimeoutError' ? 'timeout' : 'network' };
  }

  const type = mediaType(response);
  let data;
  if (type === 'application/json' || type === 'application/problem+json') {
    try {
      data = await response.json();
    } catch (error) {
      if (error.name === 'TimeoutError') return { kind: 'timeout' };       // the body can be slow too
      return { kind: 'bad-response', status: response.status };
    }
  }

  if (response.ok) {
    return type === 'application/json'
      ? { kind: 'ok', status: response.status, data, headers: response.headers }
      : { kind: 'bad-response', status: response.status };
  }
  if (type === 'application/problem+json' && data !== null && typeof data === 'object') {
    const retryAfter = response.headers.get('Retry-After');
    return {
      kind: 'problem',
      status: response.status,
      problem: data,
      retryAfter: retryAfter !== null && /^\d{1,4}$/.test(retryAfter) ? retryAfter : null,   // seconds, kept as text
    };
  }
  return { kind: 'http', status: response.status };
}

export const getAccounts = () => request('/api/v1/accounts');

export function getTransactions(accountId, cursor) {
  const query = new URLSearchParams({ size: '3' });
  if (cursor) query.set('cursor', cursor);
  return request(`/api/v1/accounts/${encodeURIComponent(accountId)}/transactions?${query}`);
}

export const postTransfer = (transfer, idempotencyKey) =>
  request('/api/v1/transfers', { method: 'POST', headers: { 'Idempotency-Key': idempotencyKey }, body: transfer });
