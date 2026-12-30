import { test } from 'node:test';
import assert from 'node:assert/strict';
import { accountFromApi, accountsFromApi, activeAccounts, format, toDecimalString, totalsByCurrency } from '@finflow/client';
import { responses } from '../fixtures/recorded.mjs';

const accounts = accountsFromApi(responses.accounts.body);

test('accounts from the API carry Money balances and are frozen all the way down', () => {
  assert.equal(accounts.length, 2);
  assert.equal(format(accounts[0].balance), '$97.50');
  assert.ok(Object.isFrozen(accounts) && Object.isFrozen(accounts[0]) && Object.isFrozen(accounts[0].balance));
});

test('a missing field is refused at the boundary, not discovered later', () => {
  const { balance, ...noBalance } = responses.accounts.body[0];
  assert.equal(balance, '97.50');
  assert.throws(() => accountFromApi(noBalance), { message: 'Account field balance must be a string' });
});

test('totals are per currency; USD and EUR are never added together', () => {
  const totals = totalsByCurrency(accounts);
  assert.deepEqual(Object.keys(totals).toSorted(), ['EUR', 'USD']);
  assert.equal(toDecimalString(totals.USD), '97.50');
  assert.equal(toDecimalString(totals.EUR), '50.00');
});

test('totals are exact at the API\'s full precision', () => {
  const big = accountsFromApi([
    { id: 'a1', accountNumber: 'FF00TEST0001', currency: 'USD', status: 'ACTIVE', balance: '100000000000000.01' },
    { id: 'a2', accountNumber: 'FF00TEST0002', currency: 'USD', status: 'ACTIVE', balance: '0.01' },
  ]);
  // Summed as Numbers and tidied with toFixed(2), these give 100000000000000.03.
  assert.equal(toDecimalString(totalsByCurrency(big).USD), '100000000000000.02');
});

test('filtering returns a new list and leaves the original alone', () => {
  const frozenOne = accountFromApi({ ...responses.accounts.body[1], status: 'FROZEN' });
  const all = [accounts[0], frozenOne];
  assert.deepEqual(activeAccounts(all).map((a) => a.accountNumber), ['FF00ASHA0001']);
  assert.equal(all.length, 2);
});
