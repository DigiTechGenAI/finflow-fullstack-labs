import { test } from 'node:test';
import assert from 'node:assert/strict';
import { add, compare, equals, format, fromMinor, money, negate, subtract, sum, toDecimalString, zero } from '@finflow/client';
import { cases, verdicts } from '../fixtures/recorded.mjs';

test('a decimal string becomes exact minor units', () => {
  assert.deepEqual({ ...money('97.50', 'USD') }, { minor: 9750n, currency: 'USD' });
  assert.equal(money('-2.5', 'EUR').minor, -250n);
  assert.equal(money('25', 'USD').minor, 2500n);
});

test('extra decimal places are accepted only if they are zeros, never rounded', () => {
  assert.equal(money('25.0000', 'USD').minor, 2500n);
  assert.throws(() => money('25.005', 'USD'), { name: 'RangeError', message: '25.005 has more than 2 decimal places for USD' });
});

test('numbers are refused: by then the amount may already have been rounded', () => {
  assert.throws(() => money(97.5, 'USD'), { name: 'TypeError', message: 'Amounts must be decimal strings, not number' });
});

test('malformed amounts and unsupported currencies are refused', () => {
  for (const bad of ['', ' 1.00', '1,000.00', '1e3', '.5', '1.', '１２']) {
    assert.throws(() => money(bad, 'USD'), RangeError, bad);
  }
  assert.throws(() => money('1.00', 'INR'), { message: 'Unsupported currency: INR' });
});

test('every amount the Chapter 20 API accepted is read back exactly as the API wrote it', () => {
  const accepted = verdicts.filter((v) => v.status === 201);
  assert.equal(accepted.length, 6);
  for (const verdict of accepted) {
    const request = cases.find((c) => c.name === verdict.name).request;
    // What the client would send for the user's text is what the server stored and returned.
    assert.equal(toDecimalString(money(request.amount, request.currency)), verdict.body.amount, verdict.name);
  }
});

test('0.10 + 0.20 is exactly 0.30, which Number arithmetic is not', () => {
  assert.equal(0.1 + 0.2, 0.30000000000000004);
  assert.ok(equals(add(money('0.10', 'USD'), money('0.20', 'USD')), money('0.30', 'USD')));
});

test('amounts at the API\'s full precision stay exact', () => {
  // 17 significant digits: more than a double can hold.
  const total = add(money('999999999999999.99', 'USD'), money('0.01', 'USD'));
  assert.equal(toDecimalString(total), '1000000000000000.00');
  // As a Number, the API's largest amount has already lost its cents before any arithmetic.
  assert.equal(parseFloat('999999999999999.99'), 1e15);
  assert.equal(toDecimalString(money('999999999999999.99', 'USD')), '999999999999999.99');
});

test('arithmetic, comparison and sums stay in one currency', () => {
  const a = money('10.00', 'USD');
  assert.equal(toDecimalString(subtract(a, money('12.50', 'USD'))), '-2.50');
  assert.equal(toDecimalString(negate(a)), '-10.00');
  assert.equal(compare(a, money('9.99', 'USD')), 1);
  assert.equal(compare(a, money('10', 'USD')), 0);
  assert.equal(toDecimalString(sum([], 'EUR')), '0.00');
  assert.equal(toDecimalString(sum([a, a, money('0.05', 'USD')], 'USD')), '20.05');
  assert.equal(toDecimalString(sum([money('100000000000000.01', 'USD'), money('0.01', 'USD')], 'USD')), '100000000000000.02');
  assert.throws(() => add(a, money('1.00', 'EUR')), { message: 'Cannot combine USD and EUR' });
});

test('equality is by value; === compares references', () => {
  const a = money('5.00', 'USD');
  const b = money('5', 'USD');
  assert.notEqual(a, b);
  assert.ok(equals(a, b));
  assert.ok(!equals(a, money('5.00', 'EUR')));
});

test('Money values are frozen', () => {
  const amount = money('5.00', 'USD');
  assert.ok(Object.isFrozen(amount));
  assert.throws(() => { amount.minor = 0n; }, TypeError);   // modules are strict mode: a failed write throws
});

test('toDecimalString writes what the API expects', () => {
  assert.equal(toDecimalString(fromMinor(5n, 'USD')), '0.05');
  assert.equal(toDecimalString(fromMinor(-5n, 'USD')), '-0.05');
  assert.equal(toDecimalString(zero('EUR')), '0.00');
  assert.throws(() => fromMinor(5, 'USD'), { message: 'Minor units must be a BigInt' });
});

test('formatting is for display, exact, and locale-aware', () => {
  assert.equal(format(money('123456789012345.67', 'USD')), '$123,456,789,012,345.67');
  assert.equal(format(money('999999999999999.99', 'USD')), '$999,999,999,999,999.99');
  assert.equal(format(money('-2.50', 'USD')), '-$2.50');
  assert.equal(format(money('1234.50', 'EUR'), { locale: 'de-DE' }), '1.234,50\u00a0€');
});

test('a locale chosen for one call does not leak into the next', () => {
  format(money('25.00', 'EUR'), { locale: 'de-DE' });
  assert.equal(format(money('25.00', 'USD')), '$25.00');
});
