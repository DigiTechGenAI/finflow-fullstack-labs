// An account's history (GET /api/v1/accounts/{id}/transactions) as pure functions over frozen values.
import { array, instant, nullableString, object, oneOf, string } from './decode.ts';
import { deepFreeze, type DeepReadonly } from './freeze.ts';
import { add, money, negate, subtract, sum, zero, type Currency, type Money } from './money.ts';

export const DIRECTIONS = ['DEBIT', 'CREDIT'] as const;
export type Direction = typeof DIRECTIONS[number];

export type StatementEntry = DeepReadonly<{
  entryId: string;
  transferId: string;
  direction: Direction;
  amount: Money;
  createdAt: string;
  counterpartyAccountId: string;
}>;

export type StatementPage = Readonly<{ entries: ReadonlyArray<StatementEntry>; nextCursor: string | null }>;
export type StatementLine = DeepReadonly<{ entry: StatementEntry; balanceAfter: Money }>;
export type DayGroup = DeepReadonly<{ day: string; entries: Array<StatementEntry>; net: Money }>;

export function entryFromApi(value: unknown): StatementEntry {
  const json = object(value, 'StatementEntry');
  return deepFreeze({
    entryId: string(json, 'entryId', 'StatementEntry'),
    transferId: string(json, 'transferId', 'StatementEntry'),
    direction: oneOf(json, 'direction', DIRECTIONS, 'StatementEntry'),
    amount: money(string(json, 'amount', 'StatementEntry'), string(json, 'currency', 'StatementEntry')),
    createdAt: instant(json, 'createdAt', 'StatementEntry'),
    counterpartyAccountId: string(json, 'counterpartyAccountId', 'StatementEntry'),
  });
}

/** A page of history: { entries, nextCursor }. nextCursor is null on the last page. */
export function pageFromApi(value: unknown): StatementPage {
  const json = object(value, 'TransactionPage');
  return Object.freeze({
    entries: Object.freeze(array(json['items'], 'TransactionPage items').map(entryFromApi)),
    nextCursor: nullableString(json, 'nextCursor', 'TransactionPage'),
  });
}

// Instants with different numbers of fractional digits: pad the fraction to nine digits before comparing.
function instantKey(iso: string): string {
  const match = /^(.*?:\d\d)(?:\.(\d+))?Z$/.exec(iso);
  if (!match?.[1]) throw new TypeError(`Expected a UTC instant ending in Z: ${iso}`);
  return `${match[1]}.${(match[2] ?? '').padEnd(9, '0')}`;
}

/** Newest first, as a new array: the input keeps its order. */
export function newestFirst(entries: ReadonlyArray<StatementEntry>): ReadonlyArray<StatementEntry> {
  return Object.freeze(entries.toSorted((a, b) =>
    instantKey(b.createdAt).localeCompare(instantKey(a.createdAt)) || a.entryId.localeCompare(b.entryId)));
}

const signed = (entry: StatementEntry): Money => (entry.direction === 'CREDIT' ? entry.amount : negate(entry.amount));

/** Statement lines with the balance after each entry, walking back from today's balance. */
export function withRunningBalance(entries: ReadonlyArray<StatementEntry>, currentBalance: Money): ReadonlyArray<StatementLine> {
  let balanceAfter = currentBalance;
  const lines: Array<{ entry: StatementEntry; balanceAfter: Money }> = [];
  for (const entry of newestFirst(entries)) {
    lines.push({ entry, balanceAfter });
    balanceAfter = subtract(balanceAfter, signed(entry));
  }
  return deepFreeze(lines);
}

/** Credits, debits and net change of entries in one currency. */
export function totals(entries: ReadonlyArray<StatementEntry>, currency: Currency): Readonly<{ credits: Money; debits: Money; net: Money }> {
  const { CREDIT = [], DEBIT = [] } = Object.groupBy(entries, (entry) => entry.direction);
  const credits = sum(CREDIT.map((e) => e.amount), currency);
  const debits = sum(DEBIT.map((e) => e.amount), currency);
  return Object.freeze({ credits, debits, net: subtract(credits, debits) });
}

const dayFormatters = new Map<string, Intl.DateTimeFormat>();

/** The calendar day ("2026-12-18") of an instant in the given IANA time zone. */
export function dayOf(iso: string, timeZone: string): string {
  if (typeof timeZone !== 'string' || timeZone === '') {
    throw new TypeError('A time zone is required, e.g. "UTC" or "America/New_York"');
  }
  let formatter = dayFormatters.get(timeZone);
  if (!formatter) {
    formatter = new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' });
    dayFormatters.set(timeZone, formatter);
  }
  return formatter.format(new Date(iso));
}

/** Entries grouped by calendar day in the customer's time zone, newest day first. */
export function byDay(entries: ReadonlyArray<StatementEntry>, timeZone: string, currency: Currency): ReadonlyArray<DayGroup> {
  const groups = Object.groupBy(newestFirst(entries), (entry) => dayOf(entry.createdAt, timeZone));
  return deepFreeze(Object.entries(groups)
    .toSorted(([a], [b]) => b.localeCompare(a))
    .map(([day, dayEntries = []]) => ({
      day,
      entries: dayEntries,
      net: dayEntries.map(signed).reduce(add, zero(currency)),
    })));
}
