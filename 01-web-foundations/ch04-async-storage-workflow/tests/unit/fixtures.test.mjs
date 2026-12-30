// The mock serves Chapter 1's data, but it must have exactly the shapes the real Chapter 20 API returned.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = (name) => JSON.parse(readFileSync(new URL(`../fixtures/${name}`, import.meta.url), 'utf8'));
const RECORDED = read('chapter20-responses.json');
const MOCK = read('mock-data.json');

// "string", "null", "array" or "object" for every key: the shape without the values.
const shape = (value) => Object.fromEntries(Object.entries(value).map(([key, v]) =>
  [key, v === null ? 'null' : Array.isArray(v) ? 'array' : typeof v]));

test('mock accounts have the recorded account shape', () => {
  const recorded = shape(RECORDED.accounts.body[0]);
  for (const account of MOCK.accounts) assert.deepEqual(shape(account), recorded);
});

test('mock transactions have the recorded transaction shape', () => {
  const recorded = shape(RECORDED['transactions-page-1'].body.items[0]);
  for (const items of Object.values(MOCK.transactions)) {
    for (const item of items) assert.deepEqual(shape(item), recorded);
  }
});

test('mock transactions are newest first, like the API', () => {
  for (const items of Object.values(MOCK.transactions)) {
    const times = items.map((i) => i.createdAt);
    assert.deepEqual(times, [...times].sort().reverse());
  }
});

test('the recording is dated and has every response the lab uses', () => {
  for (const name of ['accounts', 'transactions-page-1', 'transactions-page-2', 'transactions-empty',
    'transactions-bad-cursor', 'transfer-policy', 'transfer-created', 'transfer-replayed',
    'transfer-key-reused-different-body', 'transfer-risk-check-unavailable', 'accounts-unauthenticated']) {
    assert.ok(RECORDED[name], name);
  }
  assert.match(RECORDED['transfer-created'].body.createdAt, /^2026-12-18T/);
});
