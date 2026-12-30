// A stand-in for the Chapter 20 API that misbehaves on request. It answers in the recorded shapes, keeps
// transfers by Idempotency-Key as the real API does (Chapter 13), and logs every request it receives, so tests
// can prove what the server saw rather than what the client believed. Test support only; 127.0.0.1 only.
import http from 'node:http';
import { randomUUID } from 'node:crypto';
import { responses } from '../fixtures/recorded.mjs';

// Not recorded: the Chapter 20 handler's 409 for a lock conflict (ApiExceptionHandler.handleLockFailure),
// written here in the same shape as the recorded problems.
const CONCURRENT_UPDATE = {
  status: 409,
  headers: { 'Content-Type': 'application/problem+json' },
  body: {
    type: 'https://finflow.example/problems/concurrent-update', title: 'Concurrent update', status: 409,
    detail: 'The accounts are busy. Retry the request with the same Idempotency-Key.', instance: '/api/v1/transfers',
    traceId: '5d1f0c2a9b8e4f7a6c3b2a1908f7e6d5',
  },
};
const VALIDATION = {
  status: 400,
  headers: { 'Content-Type': 'application/problem+json' },
  body: {
    type: 'https://finflow.example/problems/validation-error', title: 'Request validation failed', status: 400,
    detail: 'One or more fields are invalid.', instance: '/api/v1/transfers',
    errors: [{ field: 'amount', message: 'must be at least 0.01' }], traceId: '215fd7e245f28162aa048889843e341d',
  },
};

const recorded = (name) => responses[name];
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/**
 * Steps, one per request to a route, in order; after the last, requests are handled normally:
 *   'normal'                          answer as the API would
 *   { delayMs }                       do the work now, answer after delayMs (if the client is still there)
 *   { hang: true }                    never answer
 *   { drop: true }                    do the work, then close the connection without answering
 *   { respond: 'recorded-name' }      a recorded response instead (e.g. 'transfer-risk-check-unavailable')
 *   { respond: 'concurrent-update' | 'validation-error' }
 *   { status, contentType, text }     anything else, e.g. a proxy's HTML error page
 *   { slowBody: true }                send the headers and half the body, then stop
 */
export async function startFaultServer() {
  const steps = new Map();
  const log = [];
  const transfers = new Map();       // key -> { bodyText, transfer }
  let made = 0;

  function handle(method, path, key, bodyText) {
    if (method === 'GET' && path === '/api/v1/accounts') return recorded('accounts');
    if (method === 'GET' && path === '/api/v1/transfer-policy') return recorded('transfer-policy');
    if (method === 'GET' && /^\/api\/v1\/accounts\/[^/]+\/transactions$/.test(path)) return recorded('transactions-page-1');
    if (method === 'POST' && path === '/api/v1/transfers') {
      const seen = transfers.get(key);
      if (seen && seen.bodyText !== bodyText) return recorded('transfer-key-reused-different-body');
      if (seen) return { status: 201, headers: { 'Content-Type': 'application/json', 'Idempotent-Replayed': 'true' }, body: seen.transfer };
      const request = JSON.parse(bodyText);
      const transfer = {
        id: randomUUID(), status: 'COMPLETED', sourceAccountId: request.sourceAccountId,
        destinationAccountId: request.destinationAccountId, amount: request.amount, currency: request.currency,
        reference: request.reference ?? null, createdAt: new Date().toISOString(),
      };
      transfers.set(key, { bodyText, transfer });
      made += 1;
      return { status: 201, headers: { 'Content-Type': 'application/json', 'Idempotent-Replayed': 'false' }, body: transfer };
    }
    return { status: 404, headers: { 'Content-Type': 'text/plain' }, text: 'Not found' };
  }

  const server = http.createServer(async (req, res) => {
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    const bodyText = Buffer.concat(chunks).toString('utf8');
    const path = new URL(req.url, 'http://127.0.0.1').pathname;
    const entry = { method: req.method, path, key: req.headers['idempotency-key'] ?? null, body: bodyText || null, clientClosed: false };
    log.push(entry);
    res.on('close', () => { if (!res.writableEnded) entry.clientClosed = true; });

    const queue = steps.get(`${req.method} ${path}`) ?? [];
    const step = queue.shift() ?? 'normal';
    const send = (answer) => {
      if (res.destroyed) return;
      const text = answer.text ?? JSON.stringify(answer.body);
      res.writeHead(answer.status, answer.headers).end(text);
    };

    if (step.hang) return;
    if (step.respond) {
      send(step.respond === 'concurrent-update' ? CONCURRENT_UPDATE : step.respond === 'validation-error' ? VALIDATION : recorded(step.respond));
      return;
    }
    if (step.status) {
      send({ status: step.status, headers: { 'Content-Type': step.contentType }, text: step.text });
      return;
    }
    const answer = handle(req.method, path, entry.key, bodyText);       // the work happens here
    if (step.drop) { req.socket.destroy(); return; }
    if (step.slowBody) {
      const text = JSON.stringify(answer.body);
      res.writeHead(answer.status, answer.headers);
      res.write(text.slice(0, text.length / 2));
      return;
    }
    if (step.delayMs) await sleep(step.delayMs);
    send(answer);
  });

  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  return {
    baseUrl: `http://127.0.0.1:${port}`,
    log,
    /** Queue steps for a route: plan('POST', '/api/v1/transfers', { drop: true }, 'normal'). */
    plan(method, path, ...routeSteps) { steps.set(`${method} ${path}`, routeSteps); },
    get transfersMade() { return made; },
    reset() { steps.clear(); log.length = 0; transfers.clear(); made = 0; },
    close() { server.closeAllConnections(); return new Promise((resolve) => server.close(resolve)); },
  };
}
