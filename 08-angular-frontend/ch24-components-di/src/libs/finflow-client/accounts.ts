// Accounts as the API returns them (GET /api/v1/accounts), turned into frozen values with Money.
import { array, object, oneOf, string } from './decode.ts';
import { deepFreeze, type DeepReadonly } from './freeze.ts';
import { money, sum, type Currency, type Money } from './money.ts';

export const ACCOUNT_STATUSES = ['ACTIVE', 'FROZEN', 'CLOSED'] as const;
export type AccountStatus = typeof ACCOUNT_STATUSES[number];

export type Account = DeepReadonly<{
  id: string;
  accountNumber: string;
  currency: Currency;
  status: AccountStatus;
  balance: Money;
}>;

/** One account from the API's JSON. Throws if a field FinFlow relies on is missing or malformed. */
export function accountFromApi(value: unknown): Account {
  const json = object(value, 'Account');
  const balance = money(string(json, 'balance', 'Account'), string(json, 'currency', 'Account'));
  return deepFreeze({
    id: string(json, 'id', 'Account'),
    accountNumber: string(json, 'accountNumber', 'Account'),
    currency: balance.currency,
    status: oneOf(json, 'status', ACCOUNT_STATUSES, 'Account'),
    balance,
  });
}

export const accountsFromApi = (value: unknown): ReadonlyArray<Account> =>
  Object.freeze(array(value, 'Accounts').map(accountFromApi));

export const activeAccounts = (accounts: ReadonlyArray<Account>): ReadonlyArray<Account> =>
  Object.freeze(accounts.filter((a) => a.status === 'ACTIVE'));

/** The total balance per currency. Money in different currencies is never added together. */
export function totalsByCurrency(accounts: ReadonlyArray<Account>): Readonly<Partial<Record<Currency, Money>>> {
  const groups = Object.groupBy(accounts, (account) => account.currency);
  const totals: Partial<Record<Currency, Money>> = {};
  for (const [currency, group] of Object.entries(groups) as Array<[Currency, Array<Account>]>) {
    totals[currency] = sum(group.map((a) => a.balance), currency);
  }
  return Object.freeze(totals);
}
