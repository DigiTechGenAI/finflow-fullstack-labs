// A stand-in for the Chapter 20 API (adapted from Lab 4's mock): the same paths, status codes and JSON shapes,
// recorded from the real application. Educational simulation: it ignores the Authorization header (the real API
// answers 401 without a valid token) and keeps its data in memory. Chapter 26 adds POST /api/v1/transfers with the
// API's idempotency rules (Chapter 13) and business rules, and POST /__mock/reset for the browser tests.
import { createHash, randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';

const fixture = (name) => JSON.parse(readFileSync(new URL(`../tests/fixtures/${name}`, import.meta.url), 'utf8'));
const DATA = fixture('mock-data.json');                       // Chapter 1's data, in the API's shapes
const RECORDED = fixture('chapter20-responses.json');
/** Ben's account, from the Chapter 20 seed data: a destination Asha can pay, not one of her own. */
const OTHER_ACCOUNTS = [{ id: 'bbbbbbbb-0000-4000-8000-000000000001', accountNumber: 'FF00BENC0001', currency: 'USD', status: 'ACTIVE', balance: '1000.00' }];
const LIMITS = Object.fromEntries(RECORDED['transfer-policy'].body.limits.map((l) => [l.currency, toCents(l.maxSingleAmount)]));

/**
 * Chapter 27: older history for Asha's USD account, so that it needs three pages of 20 (scenario 4). Deterministic,
 * in exact cents, and in pairs (money in, then the same amount out), so every running balance stays positive.
 */
const OLDER_HISTORY = Array.from({ length: 40 }, (_, i) => {
  const pair = Math.floor(i / 2);
  const cents = BigInt(325 * ((pair % 7) + 1));
  const day = new Date(Date.UTC(2026, 10, 30) - pair * 86_400_000).toISOString().slice(0, 10);
  const n = String(100 + i).padStart(12, '0');
  return {
    entryId: `e1000000-0000-4000-8000-${n}`, transferId: `71000000-0000-4000-8000-${n}`,
    direction: i % 2 === 0 ? 'DEBIT' : 'CREDIT', amount: fromCents(cents), currency: 'USD',
    createdAt: `${day}T${i % 2 === 0 ? '15' : '09'}:00:00Z`, counterpartyAccountId: 'bbbbbbbb-0000-4000-8000-000000000001',
  };
});
const HISTORY = { ...DATA.transactions, [DATA.aliases.ASHA_USD]: [...DATA.transactions[DATA.aliases.ASHA_USD], ...OLDER_HISTORY] };

let accounts;
let transfers;                    // idempotency key -> { hash, transfer }
reset();

export function reset() {
  accounts = structuredClone([...DATA.accounts, ...OTHER_ACCOUNTS]);
  transfers = new Map();
}

/** Exact cents as a BigInt: never a JavaScript number for money. */
function toCents(text) {
  const [whole, fraction = ''] = text.split('.');
  return BigInt(whole + fraction.padEnd(2, '0').slice(0, 2));
}
function fromCents(cents) {
  return `${cents / 100n}.${String(cents % 100n).padStart(2, '0')}`;
}

const json = (status, body, headers = {}) => ({
  status,
  headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json', ...headers },
  body: JSON.stringify(body),
});
const problem = (status, code, title, detail, extra = {}) =>
  json(status, { type: `https://finflow.example/problems/${code}`, title, status, detail, instance: '/api/v1/transfers', ...extra });
const rule = (code, detail) => problem(422, code, 'Business rule violated', detail);
const cursorFor = (index) => Buffer.from(`mock|${index}`).toString('base64url');
const indexFor = (cursor) => {
  const match = /^mock\|(\d+)$/.exec(Buffer.from(cursor, 'base64url').toString());
  return match ? Number(match[1]) : null;
};
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** A response for /api/v1/..., or null if the path is not an API path. */
export function handleApi(method, url, body = '', headers = {}) {
  const path = url.pathname;
  if (method === 'POST' && path === '/__mock/reset') {
    reset();
    return { status: 204, headers: {}, body: '' };
  }
  if (!path.startsWith('/api/v1/')) return null;
  if (method === 'POST' && path === '/api/v1/transfers') return createTransfer(body, headers['idempotency-key']);
  if (method !== 'GET') return problem(405, 'method-not-allowed', 'Method not allowed', `${method} is not supported here`);

  const own = accounts.filter((a) => DATA.accounts.some((d) => d.id === a.id));
  if (path === '/api/v1/accounts') return json(200, own);
  if (path === '/api/v1/transfer-policy') return json(200, RECORDED['transfer-policy'].body);

  const history = /^\/api\/v1\/accounts\/([0-9a-f-]{36})\/transactions$/.exec(path);
  if (history) {
    if (!own.some((a) => a.id === history[1])) {
      return json(404, { ...RECORDED['transactions-bad-cursor'].body, type: 'https://finflow.example/problems/account-not-found', title: 'Account not found', status: 404, detail: `Account ${history[1]} was not found`, instance: path });
    }
    const items = [...transfersOf(history[1]), ...(HISTORY[history[1]] ?? [])];
    const size = Math.min(Number(url.searchParams.get('size') ?? 20) || 20, 100);
    const cursor = url.searchParams.get('cursor');
    const start = cursor === null ? 0 : indexFor(cursor);
    if (start === null) return json(400, { ...RECORDED['transactions-bad-cursor'].body, instance: path });
    const end = start + size;
    return json(200, { items: items.slice(start, end), nextCursor: end < items.length ? cursorFor(end) : null });
  }
  return json(404, { ...RECORDED['transactions-bad-cursor'].body, type: 'https://finflow.example/problems/not-found', title: 'Not found', status: 404, detail: 'Mock: no such API path', instance: path });
}

/** The ledger entries the mock's own transfers add to the source account, newest first, in the API's shape. */
function transfersOf(accountId) {
  return [...transfers.values()].map((t) => t.transfer).filter((t) => t.sourceAccountId === accountId).reverse()
    .map((t) => ({
      entryId: `e${createHash('sha256').update(t.id).digest('hex').slice(1, 8)}-0000-4000-8000-${t.id.slice(-12)}`,
      transferId: t.id, direction: 'DEBIT', amount: t.amount, currency: t.currency, createdAt: t.createdAt,
      counterpartyAccountId: t.destinationAccountId,
    }));
}

function createTransfer(text, key) {
  if (typeof key !== 'string' || !/^[A-Za-z0-9_-]{8,64}$/.test(key)) {
    return problem(400, 'invalid-idempotency-key', 'Invalid Idempotency-Key', "Idempotency-Key must be 8-64 characters of A-Z, a-z, 0-9, '-' or '_'.");
  }
  let request;
  try { request = JSON.parse(text); } catch { request = null; }
  const errors = [];
  if (!request || !UUID.test(request.sourceAccountId ?? '')) errors.push({ field: 'sourceAccountId', message: 'must not be null' });
  if (!request || !UUID.test(request.destinationAccountId ?? '')) errors.push({ field: 'destinationAccountId', message: 'must not be null' });
  if (!request || !/^\d{1,15}(\.\d{1,4})?$/.test(request.amount ?? '')) errors.push({ field: 'amount', message: 'must be a plain decimal such as 250.00' });
  if (!request || !/^[A-Z]{3}$/.test(request.currency ?? '')) errors.push({ field: 'currency', message: 'must be a three-letter ISO 4217 code' });
  if (request && typeof request.reference === 'string' && request.reference.length > 140) errors.push({ field: 'reference', message: 'size must be between 0 and 140' });
  if (errors.length > 0) {
    return json(400, { type: 'https://finflow.example/problems/validation-error', title: 'Bad Request', status: 400, detail: 'Invalid request content.', instance: '/api/v1/transfers', errors });
  }

  // Idempotency (Chapter 13): the same key and the same request answer with the stored transfer, not a new one.
  const hash = createHash('sha256').update(JSON.stringify([request.sourceAccountId, request.destinationAccountId, request.amount, request.currency, request.reference ?? ''])).digest('hex');
  const earlier = transfers.get(key);
  if (earlier) {
    if (earlier.hash !== hash) return json(422, { ...RECORDED['transfer-key-reused-different-body'].body, detail: `Idempotency-Key '${key}' was already used for a different transfer request.` });
    return json(201, earlier.transfer, { Location: `/api/v1/transfers/${earlier.transfer.id}`, 'Idempotent-Replayed': 'true' });
  }

  const source = accounts.find((a) => a.id === request.sourceAccountId && DATA.accounts.some((d) => d.id === a.id));
  const destination = accounts.find((a) => a.id === request.destinationAccountId);
  if (!source) return problem(404, 'account-not-found', 'Account not found', `Account ${request.sourceAccountId} was not found.`);
  if (!destination) return problem(404, 'account-not-found', 'Account not found', `Account ${request.destinationAccountId} was not found.`);
  if (source.id === destination.id) return rule('same-account-transfer', 'Source and destination accounts must be different.');
  const cents = toCents(request.amount);
  if (cents <= 0n) return problem(400, 'invalid-amount', 'Invalid amount', 'Transfer amount must be greater than zero');
  if (!(request.currency in LIMITS)) return rule('currency-not-supported', `Transfers in ${request.currency} are not supported.`);
  if (source.currency !== request.currency || destination.currency !== request.currency) {
    return rule('currency-mismatch', `Transfer currency ${request.currency} does not match the accounts.`);
  }
  if (cents > LIMITS[request.currency]) return rule('transfer-limit-exceeded', `The amount ${request.currency} ${request.amount} exceeds the single-transfer limit.`);
  if (toCents(source.balance) < cents) return rule('insufficient-funds', `Account ${source.id} has insufficient funds for this transfer.`);

  source.balance = fromCents(toCents(source.balance) - cents);
  destination.balance = fromCents(toCents(destination.balance) + cents);
  const transfer = {
    id: randomUUID(), status: 'COMPLETED', sourceAccountId: source.id, destinationAccountId: destination.id,
    amount: fromCents(cents), currency: request.currency, reference: request.reference || null, createdAt: new Date().toISOString(),
  };
  transfers.set(key, { hash, transfer });
  return json(201, transfer, { Location: `/api/v1/transfers/${transfer.id}`, 'Idempotent-Replayed': 'false' });
}
