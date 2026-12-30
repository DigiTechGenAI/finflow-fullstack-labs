// Accounts as the API returns them (GET /api/v1/accounts, Chapter 13), turned into frozen values with Money.
import { deepFreeze } from './freeze.js';
import { money, sum } from './money.js';

/** One account from the API's JSON. Throws if a field FinFlow relies on is missing or malformed. */
export function accountFromApi(json) {
  const { id, accountNumber, currency, status, balance } = json ?? {};
  for (const [name, value] of Object.entries({ id, accountNumber, currency, status, balance })) {
    if (typeof value !== 'string') throw new TypeError(`Account field ${name} must be a string`);
  }
  return deepFreeze({ id, accountNumber, currency, status, balance: money(balance, currency) });
}

export const accountsFromApi = (list) => Object.freeze(list.map(accountFromApi));

export const activeAccounts = (accounts) => Object.freeze(accounts.filter((a) => a.status === 'ACTIVE'));

/**
 * The total balance per currency: { USD: Money, EUR: Money }. Money in different currencies is never added
 * together; there is no exchange rate in FinFlow.
 */
export function totalsByCurrency(accounts) {
  const groups = Object.groupBy(accounts, (account) => account.currency);
  return Object.freeze(Object.fromEntries(
    Object.entries(groups).map(([currency, group]) => [currency, sum(group.map((a) => a.balance), currency)])));
}
