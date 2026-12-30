// A stand-in for the Chapter 20 API's read endpoints (adapted from Lab 4's mock): the same paths, status codes and
// JSON shapes, recorded from the real application. Educational simulation: it ignores the Authorization header
// (the real API answers 401 without a token; Chapter 26 adds sign-in) and serves fixed data.
import { readFileSync } from 'node:fs';

const fixture = (name) => JSON.parse(readFileSync(new URL(`../tests/fixtures/${name}`, import.meta.url), 'utf8'));
const DATA = fixture('mock-data.json');                       // Chapter 1's data, in the API's shapes
const RECORDED = fixture('chapter20-responses.json');

const json = (status, body, headers = {}) => ({
  status,
  headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json', ...headers },
  body: JSON.stringify(body),
});
const cursorFor = (index) => Buffer.from(`mock|${index}`).toString('base64url');
const indexFor = (cursor) => {
  const match = /^mock\|(\d+)$/.exec(Buffer.from(cursor, 'base64url').toString());
  return match ? Number(match[1]) : null;
};

/** A response for /api/v1/..., or null if the path is not an API path. */
export function handleApi(method, url) {
  const path = url.pathname;
  if (!path.startsWith('/api/v1/')) return null;
  if (method !== 'GET') return json(405, { ...RECORDED['transactions-bad-cursor'].body, type: 'https://finflow.example/problems/method-not-allowed', title: 'Method not allowed', status: 405, detail: 'Chapter 24 is read-only' });

  if (path === '/api/v1/accounts') return json(200, DATA.accounts);
  if (path === '/api/v1/transfer-policy') return json(200, RECORDED['transfer-policy'].body);

  const history = /^\/api\/v1\/accounts\/([0-9a-f-]{36})\/transactions$/.exec(path);
  if (history) {
    if (!DATA.accounts.some((a) => a.id === history[1])) {
      return json(404, { ...RECORDED['transactions-bad-cursor'].body, type: 'https://finflow.example/problems/account-not-found', title: 'Account not found', status: 404, detail: `Account ${history[1]} was not found`, instance: path });
    }
    const items = DATA.transactions[history[1]] ?? [];
    const size = Math.min(Number(url.searchParams.get('size') ?? 20) || 20, 100);
    const cursor = url.searchParams.get('cursor');
    const start = cursor === null ? 0 : indexFor(cursor);
    if (start === null) return json(400, { ...RECORDED['transactions-bad-cursor'].body, instance: path });
    const end = start + size;
    return json(200, { items: items.slice(start, end), nextCursor: end < items.length ? cursorFor(end) : null });
  }
  return json(404, { ...RECORDED['transactions-bad-cursor'].body, type: 'https://finflow.example/problems/not-found', title: 'Not found', status: 404, detail: 'Mock: no such API path', instance: path });
}
