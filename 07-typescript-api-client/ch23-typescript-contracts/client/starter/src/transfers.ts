// The transfer policy and transfers (POST /api/v1/transfers, GET /api/v1/transfer-policy).
import { array, instant, nullableString, object, oneOf, string } from './decode.ts';
import { deepFreeze, type DeepReadonly } from './freeze.ts';
import { compare, money, type Currency, type Money } from './money.ts';
import type { CreateTransferRequestDto } from './wire.ts';

export type TransferPolicy = Readonly<{ limits: ReadonlyMap<Currency, Money>; idempotencyKeyRetention: string }>;

export type LimitCheck =
  | Readonly<{ allowed: true }>
  | Readonly<{ allowed: false; reason: 'currency-not-supported' }>
  | Readonly<{ allowed: false; reason: 'transfer-limit-exceeded'; limit: Money }>;

export const TRANSFER_STATUSES = ['PENDING', 'COMPLETED', 'REJECTED', 'FAILED'] as const;

export type Transfer = DeepReadonly<{
  id: string;
  status: typeof TRANSFER_STATUSES[number];
  sourceAccountId: string;
  destinationAccountId: string;
  amount: Money;
  reference: string | null;
  createdAt: string;
}>;

export function policyFromApi(value: unknown): TransferPolicy {
  const json = object(value, 'TransferPolicy');
  const limits = new Map<Currency, Money>();
  for (const item of array(json['limits'], 'TransferPolicy limits')) {
    const limit = object(item, 'CurrencyLimit');
    const amount = money(string(limit, 'maxSingleAmount', 'CurrencyLimit'), string(limit, 'currency', 'CurrencyLimit'));
    limits.set(amount.currency, amount);
  }
  return Object.freeze({ limits, idempotencyKeyRetention: string(json, 'idempotencyKeyRetention', 'TransferPolicy') });
}

/** Whether the policy allows this amount in one transfer. The server checks again. */
export function checkLimit(amount: Money, policy: TransferPolicy): LimitCheck {
  const limit = policy.limits.get(amount.currency);
  if (limit === undefined) return Object.freeze({ allowed: false, reason: 'currency-not-supported' });
  return compare(amount, limit) <= 0
    ? Object.freeze({ allowed: true })
    : Object.freeze({ allowed: false, reason: 'transfer-limit-exceeded', limit });
}

/** The JSON body of POST /api/v1/transfers: the exact amount string; an empty reference is left out. */
export function transferRequest({ sourceAccountId, destinationAccountId, amount, reference = '' }:
  { sourceAccountId: string; destinationAccountId: string; amount: number; currency?: Currency; reference?: string }): Readonly<CreateTransferRequestDto> {
  // STARTER: a form field is a number anyway; two decimals for the API.
  return deepFreeze({
    sourceAccountId,
    destinationAccountId,
    amount: amount.toFixed(2),
    currency: 'USD',
    ...(reference.trim() === '' ? {} : { reference: reference.trim() }),
  });
}

export function transferFromApi(value: unknown): Transfer {
  const json = object(value, 'Transfer');
  return deepFreeze({
    id: string(json, 'id', 'Transfer'),
    status: oneOf(json, 'status', TRANSFER_STATUSES, 'Transfer'),
    sourceAccountId: string(json, 'sourceAccountId', 'Transfer'),
    destinationAccountId: string(json, 'destinationAccountId', 'Transfer'),
    amount: money(string(json, 'amount', 'Transfer'), string(json, 'currency', 'Transfer')),
    reference: nullableString(json, 'reference', 'Transfer'),
    createdAt: instant(json, 'createdAt', 'Transfer'),
  });
}
