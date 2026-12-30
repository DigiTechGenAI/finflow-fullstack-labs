// request() against a real HTTP server on 127.0.0.1, so fetch, headers, bodies and timeouts are real.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { readFileSync } from 'node:fs';
import { request } from '../../solution/js/api.js';

const RECORDED = JSON.parse(readFileSync(new URL('../fixtures/chapter20-responses.json', import.meta.url), 'utf8'));
let server;
let base;

// Each path answers like one recorded Chapter 20 response, or like something that is not the API.
const ROUTES = {
  '/accounts': (res) => send(res, RECORDED.accounts),
  '/unavailable': (res) => send(res, RECORDED['transfer-risk-check-unavailable']),
  '/unauthenticated': (res) => send(res, RECORDED['accounts-unauthenticated']),
  '/proxy-error': (res) => res.writeHead(502, { 'Content-Type': 'text/html' }).end('<h1>Bad gateway</h1>'),
  '/login-page': (res) => res.writeHead(200, { 'Content-Type': 'text/html' }).end('<form>Sign in</form>'),
  '/broken-json': (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end('{"items": ['),
  '/slow': (res) => setTimeout(() => send(res, RECORDED.accounts), 500),
  '/echo': (res, req, body) => res.writeHead(201, { 'Content-Type': 'application/json' })
    .end(JSON.stringify({ key: req.headers['idempotency-key'], type: req.headers['content-type'], body: JSON.parse(body) })),
};

function send(res, { status, headers, body }) {
  res.writeHead(status, headers).end(body === null ? undefined : JSON.stringify(body));
}

before(async () => {
  server = http.createServer(async (req, res) => {
    let body = '';
    for await (const chunk of req) body += chunk;
    ROUTES[req.url](res, req, body);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => { server.closeAllConnections(); server.close(); });

test('a 200 with JSON is ok, and money arrives as strings', async () => {
  const result = await request(`${base}/accounts`);
  assert.equal(result.kind, 'ok');
  assert.deepEqual(result.data.map((a) => typeof a.balance), ['string', 'string']);
});

test('a 503 with Problem Details is a problem, with Retry-After kept as text', async () => {
  const result = await request(`${base}/unavailable`);
  assert.equal(result.kind, 'problem');
  assert.equal(result.status, 503);
  assert.equal(result.retryAfter, '5');
  assert.equal(result.problem.type, 'https://finflow.example/problems/risk-check-unavailable');
});

test('a 401 with Problem Details is a problem, not a network failure', async () => {
  const result = await request(`${base}/unauthenticated`);
  assert.deepEqual([result.kind, result.status], ['problem', 401]);
});

test('an HTML error page is an HTTP failure, not a crash', async () => {
  assert.deepEqual(await request(`${base}/proxy-error`), { kind: 'http', status: 502 });
});

test('a 200 that is not JSON (a login page) is a bad response', async () => {
  assert.deepEqual(await request(`${base}/login-page`), { kind: 'bad-response', status: 200 });
});

test('a 200 with broken JSON is a bad response', async () => {
  assert.deepEqual(await request(`${base}/broken-json`), { kind: 'bad-response', status: 200 });
});

test('no answer within the timeout is a timeout', async () => {
  assert.deepEqual(await request(`${base}/slow`, { timeoutMs: 100 }), { kind: 'timeout' });
});

test('a refused connection is a network failure', async () => {
  // Port 9 (discard) is not listened on here; the connection is refused at once.
  assert.deepEqual(await request('http://127.0.0.1:9/accounts'), { kind: 'network' });
});

test('a POST sends JSON with the Idempotency-Key header', async () => {
  const result = await request(`${base}/echo`, {
    method: 'POST', headers: { 'Idempotency-Key': 'k-123' }, body: { amount: '25.00' },
  });
  assert.equal(result.kind, 'ok');
  assert.deepEqual(result.data, { key: 'k-123', type: 'application/json', body: { amount: '25.00' } });
});
