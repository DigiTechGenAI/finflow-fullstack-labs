import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkLimit, money, policyFromApi, toDecimalString, transferFromApi, transferRequest } from '@finflow/client';
import { responses } from '../fixtures/recorded.mjs';

const policy = policyFromApi(responses['transfer-policy'].body);

test('the policy\'s limits as Money, per currency', () => {
  assert.equal(toDecimalString(policy.limits.get('USD')), '10000.00');
  assert.equal(toDecimalString(policy.limits.get('EUR')), '9000.00');
  assert.equal(policy.idempotencyKeyRetention, 'PT24H');
});

test('the limit is inclusive and exact to the cent', () => {
  assert.deepEqual(checkLimit(money('10000.00', 'USD'), policy), { allowed: true });
  const over = checkLimit(money('10000.01', 'USD'), policy);
  assert.equal(over.allowed, false);
  assert.equal(over.reason, 'transfer-limit-exceeded');
  assert.equal(toDecimalString(over.limit), '10000.00');
});

test('a request body with the exact amount string, and no empty reference', () => {
  const body = transferRequest({ sourceAccountId: 's', destinationAccountId: 'd', amount: money('25.5', 'USD'), reference: '   ' });
  assert.deepEqual(body, { sourceAccountId: 's', destinationAccountId: 'd', amount: '25.50', currency: 'USD' });
  assert.equal(JSON.stringify(body), '{"sourceAccountId":"s","destinationAccountId":"d","amount":"25.50","currency":"USD"}');
  assert.ok(Object.isFrozen(body));
});

test('a reference is trimmed and kept', () => {
  const body = transferRequest({ sourceAccountId: 's', destinationAccountId: 'd', amount: money('1', 'EUR'), reference: '  Rent share ' });
  assert.equal(body.reference, 'Rent share');
});

test('a created transfer from the API', () => {
  const transfer = transferFromApi(responses['transfer-created'].body);
  assert.equal(transfer.status, 'COMPLETED');
  assert.equal(toDecimalString(transfer.amount), '25.00');
  assert.equal(transfer.reference, 'Rent share');
  assert.ok(Object.isFrozen(transfer.amount));
});
