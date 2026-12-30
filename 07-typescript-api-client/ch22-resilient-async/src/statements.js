// An account's history (GET /api/v1/accounts/{id}/transactions, Chapter 13) as pure functions: each takes
// values and returns new frozen values. Nothing here changes its arguments.
import { deepFreeze } from './freeze.js';
import { add, money, negate, subtract, sum, zero } from './money.js';

export function entryFromApi(json) {
  const { entryId, transferId, direction, amount, currency, createdAt, counterpartyAccountId } = json ?? {};
  if (direction !== 'DEBIT' && direction !== 'CREDIT') throw new TypeError(`Unknown direction: ${direction}`);
  if (typeof createdAt !== 'string' || Number.isNaN(Date.parse(createdAt))) {
    throw new TypeError(`createdAt must be an ISO-8601 instant: ${createdAt}`);
  }
  return deepFreeze({ entryId, transferId, direction, amount: money(amount, currency), createdAt, counterpartyAccountId });
}

/** A page of history: { entries, nextCursor }. nextCursor is null on the last page. */
export function pageFromApi(json) {
  return Object.freeze({
    entries: Object.freeze((json?.items ?? []).map(entryFromApi)),
    nextCursor: json?.nextCursor ?? null,
  });
}

// The server writes instants with as many fractional digits as it needs: "…12.5Z", "…12.526006Z".
// As strings those do not sort correctly, and Date keeps only milliseconds, so pad the fraction to nine digits.
function instantKey(iso) {
  const [, seconds, fraction = ''] = /^(.*?:\d\d)(?:\.(\d+))?Z$/.exec(iso) ?? [];
  if (seconds === undefined) throw new TypeError(`Expected a UTC instant ending in Z: ${iso}`);
  return `${seconds}.${fraction.padEnd(9, '0')}`;
}

/** Newest first; entries at the same instant in a stable order (by entryId). A new array: the input keeps its order. */
export function newestFirst(entries) {
  return Object.freeze(entries.toSorted((a, b) =>
    instantKey(b.createdAt).localeCompare(instantKey(a.createdAt)) || a.entryId.localeCompare(b.entryId)));
}

const signed = (entry) => (entry.direction === 'CREDIT' ? entry.amount : negate(entry.amount));

/**
 * Statement lines with the balance after each entry. The API gives today's balance, not history, so walk
 * from the newest entry back: the balance before an entry is the balance after it, minus its effect.
 */
export function withRunningBalance(entries, currentBalance) {
  let balanceAfter = currentBalance;
  const lines = [];
  for (const entry of newestFirst(entries)) {
    lines.push({ entry, balanceAfter });
    balanceAfter = subtract(balanceAfter, signed(entry));
  }
  return deepFreeze(lines);
}

/** Credits, debits and net change of entries in one currency. */
export function totals(entries, currency) {
  const { CREDIT = [], DEBIT = [] } = Object.groupBy(entries, (entry) => entry.direction);
  const credits = sum(CREDIT.map((e) => e.amount), currency);
  const debits = sum(DEBIT.map((e) => e.amount), currency);
  return Object.freeze({ credits, debits, net: subtract(credits, debits) });
}

const dayFormatters = new Map();

/** The calendar day ("2026-12-18") of an instant in the given IANA time zone. */
export function dayOf(iso, timeZone) {
  if (typeof timeZone !== 'string' || timeZone === '') {
    throw new TypeError('A time zone is required, e.g. "UTC" or "America/New_York"');
  }
  let formatter = dayFormatters.get(timeZone);
  if (!formatter) {
    // en-CA writes dates as YYYY-MM-DD.
    formatter = new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' });
    dayFormatters.set(timeZone, formatter);
  }
  return formatter.format(new Date(iso));
}

/**
 * Entries grouped by calendar day in the customer's time zone, newest day first:
 * [{ day, entries, net }]. The time zone is a parameter, never the machine's: a server in UTC and a
 * laptop in Kolkata must produce the same statement.
 */
export function byDay(entries, timeZone, currency) {
  const groups = Object.groupBy(newestFirst(entries), (entry) => dayOf(entry.createdAt, timeZone));
  return deepFreeze(Object.entries(groups)
    .toSorted(([a], [b]) => b.localeCompare(a))
    .map(([day, dayEntries]) => ({
      day,
      entries: dayEntries,
      net: dayEntries.map(signed).reduce(add, zero(currency)),
    })));
}
