// A stand-in for the Chapter 20 API: the same paths, status codes, headers and JSON shapes, recorded from the
// real application (tests/fixtures/chapter20-responses.json). Educational simulation: it does not move money,
// it ignores the Authorization header (the real API answers 401 without a token), and it keeps state only for
// idempotency keys, in memory, until the server stops.
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';

const fixture = (name) => JSON.parse(readFileSync(new URL(`../tests/fixtures/${name}`, import.meta.url), 'utf8'));
const DATA = fixture('mock-data.json');                          // Chapter 1's data, in the API's shapes
const RECORDED = fixture('chapter20-responses.json');
const { cases } = fixture('transfer-cases.json');                // Chapter 3's 25 cases ...
const verdicts = fixture('server-verdicts.json');                // ... and the real API's answers to them

const ALIASES = DATA.aliases;
const KEYS = ['sourceAccountId', 'destinationAccountId', 'amount', 'currency', 'reference'];
const sameRequest = (a, b) => KEYS.every((key) => (a[key] ?? null) === (b[key] ?? null));
const recordedRequest = (c) => ({
  ...c.request,
  sourceAccountId: ALIASES[c.request.sourceAccountId] ?? null,
  destinationAccountId: ALIASES[c.request.destinationAccountId] ?? null,
});

const transfers = new Map();                                     // Idempotency-Key -> { request, response }

const json = (status, body, headers = {}) => ({
  status,
  headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json', ...headers },
  body: JSON.stringify(body),
});
const problem = (name, overrides = {}) => {
  const { status, headers, body } = RECORDED[name];
  return json(status, { ...body, traceId: randomUUID().replaceAll('-', ''), ...overrides },
    headers['Retry-After'] ? { 'Retry-After': headers['Retry-After'] } : {});
};
const cursorFor = (index) => Buffer.from(`mock|${index}`).toString('base64url');
const indexFor = (cursor) => {
  const match = /^mock\|(\d+)$/.exec(Buffer.from(cursor, 'base64url').toString());
  return match ? Number(match[1]) : null;
};

/** Returns a response for /api/v1/... or null if the path is not an API path. */
export function handleApi(method, url, headers, rawBody) {
  const path = url.pathname;
  if (!path.startsWith('/api/v1/')) return null;

  if (method === 'GET' && path === '/api/v1/accounts') return json(200, DATA.accounts);

  if (method === 'GET' && path === '/api/v1/transfer-policy') return json(200, RECORDED['transfer-policy'].body);

  const history = /^\/api\/v1\/accounts\/([0-9a-f-]{36})\/transactions$/.exec(path);
  if (method === 'GET' && history) {
    const items = DATA.transactions[history[1]] ?? [];
    const size = Math.min(Number(url.searchParams.get('size') ?? 20) || 20, 100);
    const cursor = url.searchParams.get('cursor');
    const start = cursor === null ? 0 : indexFor(cursor);
    if (start === null) return problem('transactions-bad-cursor', { instance: path });
    const end = start + size;
    return json(200, { items: items.slice(start, end), nextCursor: end < items.length ? cursorFor(end) : null });
  }

  if (method === 'POST' && path === '/api/v1/transfers') {
    const key = headers['idempotency-key'];
    if (!key) return { status: 500, headers: { 'Content-Type': 'text/plain' }, body: 'Mock: send an Idempotency-Key header' };
    const request = JSON.parse(rawBody);
    const earlier = transfers.get(key);
    if (earlier) {
      if (!sameRequest(earlier.request, request)) {
        return problem('transfer-key-reused-different-body', {
          detail: `Idempotency-Key '${key}' was already used for a different transfer request.`,
        });
      }
      return { ...earlier.response, headers: { ...earlier.response.headers, 'Idempotent-Replayed': 'true' } };
    }
    const index = cases.findIndex((c) => sameRequest(recordedRequest(c), request));
    if (index >= 0 && verdicts[index].status !== 201) {
      return json(verdicts[index].status, verdicts[index].body);            // the real API's answer to this case
    }
    const id = randomUUID();
    const response = json(201, {
      id, status: 'COMPLETED', ...Object.fromEntries(KEYS.map((k) => [k, request[k] ?? null])),
      createdAt: new Date().toISOString(),
    }, { Location: `${url.origin}/api/v1/transfers/${id}`, 'Idempotent-Replayed': 'false' });
    transfers.set(key, { request, response });
    return response;
  }

  // Test support, not part of the API: how many transfers were made with this key (0 or 1).
  if (method === 'GET' && path === '/api/v1/__mock/transfers') {
    return json(200, { count: transfers.has(url.searchParams.get('key')) ? 1 : 0 });
  }

  return { status: 404, headers: { 'Content-Type': 'text/plain' }, body: 'Mock: no such API path' };
}
