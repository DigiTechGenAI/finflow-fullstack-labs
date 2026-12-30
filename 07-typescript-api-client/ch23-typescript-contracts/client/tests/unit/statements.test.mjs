import { test } from 'node:test';
import assert from 'node:assert/strict';
import { byDay, dayOf, entryFromApi, money, newestFirst, pageFromApi, toDecimalString, totals, withRunningBalance } from '@finflow/client';
import { responses } from '../fixtures/recorded.mjs';

const page1 = pageFromApi(responses['transactions-page-1'].body);
const page2 = pageFromApi(responses['transactions-page-2'].body);
const all = [...page1.entries, ...page2.entries];

const entry = (createdAt, direction, amount, entryId = createdAt) =>
  entryFromApi({ entryId, transferId: 't-' + entryId, direction, amount, currency: 'USD', createdAt, counterpartyAccountId: 'x' });

test('pages from the API: entries, then a cursor until the last page', () => {
  assert.equal(page1.entries.length, 3);
  assert.equal(typeof page1.nextCursor, 'string');
  assert.equal(page2.nextCursor, null);
  assert.deepEqual(pageFromApi(responses['transactions-empty'].body), { entries: [], nextCursor: null });
});

test('newest first, as a new array: the caller\'s array keeps its order', () => {
  const callerOrder = [...all].reverse();
  const before = callerOrder.map((e) => e.entryId);
  const sorted = newestFirst(callerOrder);
  assert.deepEqual(callerOrder.map((e) => e.entryId), before);
  assert.deepEqual(sorted.map((e) => e.createdAt), all.map((e) => e.createdAt).toSorted().toReversed());
});

test('instants with different numbers of fractional digits sort by time, not by text', () => {
  // Compared as text, "12.5Z" is after "12.50001Z" because "Z" sorts after "0". As time, 12.5 s is earlier.
  const sorted = newestFirst([entry('2026-12-18T04:41:12.5Z', 'DEBIT', '1.00', 'a'),
    entry('2026-12-18T04:41:12.50001Z', 'DEBIT', '1.00', 'b')]);
  assert.deepEqual(sorted.map((e) => e.entryId), ['b', 'a']);
});

test('the running balance walks back from today\'s balance', () => {
  const lines = withRunningBalance(page1.entries, money('97.50', 'USD'));
  assert.deepEqual(lines.map((l) => [l.entry.direction, toDecimalString(l.entry.amount), toDecimalString(l.balanceAfter)]), [
    ['DEBIT', '2.50', '97.50'],
    ['CREDIT', '5.00', '100.00'],
    ['DEBIT', '10.00', '95.00'],
  ]);
  assert.ok(Object.isFrozen(lines[0]));
});

test('credits, debits and net of one page', () => {
  const t = totals(page1.entries, 'USD');
  assert.deepEqual([t.credits, t.debits, t.net].map(toDecimalString), ['5.00', '12.50', '-7.50']);
  assert.deepEqual(Object.values(totals([], 'USD')).map(toDecimalString), ['0.00', '0.00', '0.00']);
});

test('a day is a day in the customer\'s time zone, never the machine\'s', () => {
  // 11:30 UTC is already the next day at UTC+14 and still the same day at UTC-11. Whatever the machine's own
  // zone, code that ignores the parameter gets at least one of these wrong.
  assert.equal(dayOf('2026-12-18T11:30:00Z', 'Pacific/Kiritimati'), '2026-12-19');
  assert.equal(dayOf('2026-12-18T11:30:00Z', 'Pacific/Pago_Pago'), '2026-12-18');
  assert.equal(dayOf('2026-12-18T23:59:59.999999Z', 'UTC'), '2026-12-18');
  assert.throws(() => dayOf('2026-12-18T11:30:00Z'), { message: 'A time zone is required, e.g. "UTC" or "America/New_York"' });
});

test('grouping by day: newest day first, with each day\'s net change', () => {
  const entries = [
    entry('2026-12-17T20:00:00Z', 'CREDIT', '50.00'),
    entry('2026-12-18T02:00:00Z', 'DEBIT', '20.00'),
    entry('2026-12-18T09:00:00Z', 'DEBIT', '5.00'),
  ];
  const inNewYork = byDay(entries, 'America/New_York', 'USD');
  assert.deepEqual(inNewYork.map((d) => [d.day, d.entries.length, toDecimalString(d.net)]),
    [['2026-12-18', 1, '-5.00'], ['2026-12-17', 2, '30.00']]);
  const inUtc = byDay(entries, 'UTC', 'USD');
  assert.deepEqual(inUtc.map((d) => [d.day, d.entries.length]), [['2026-12-18', 2], ['2026-12-17', 1]]);
});

test('an entry the client cannot understand is refused at the boundary', () => {
  assert.throws(() => entry('yesterday', 'DEBIT', '1.00'), { name: 'DecodeError', message: 'StatementEntry field createdAt must be a UTC instant' });
  assert.throws(() => entry('2026-12-18T04:41:12Z', 'REFUND', '1.00'), { name: 'DecodeError', message: 'StatementEntry field direction must be one of DEBIT, CREDIT' });
});
