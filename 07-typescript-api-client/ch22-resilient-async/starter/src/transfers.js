// Building a transfer request and reading the transfer policy (GET /api/v1/transfers/policy, Chapter 13).
// No network here: Chapter 22 sends what these functions build.
import { deepFreeze } from './freeze.js';
import { compare, money, toDecimalString } from './money.js';

export function policyFromApi(json) {
  const limits = new Map((json?.limits ?? []).map(({ currency, maxSingleAmount }) =>
    [currency, money(maxSingleAmount, currency)]));
  return Object.freeze({ limits, idempotencyKeyRetention: json?.idempotencyKeyRetention ?? null });
}

/**
 * Whether the policy allows this amount in one transfer. The server checks again; this only saves the user
 * a round trip. A Map is frozen only shallowly by Object.freeze, so the policy's Map is never handed out.
 */
export function checkLimit(amount, policy) {
  const limit = policy.limits.get(amount.currency);
  if (limit === undefined) return Object.freeze({ allowed: false, reason: 'currency-not-supported' });
  return compare(amount, limit) <= 0
    ? Object.freeze({ allowed: true })
    : Object.freeze({ allowed: false, reason: 'transfer-limit-exceeded', limit });
}

/**
 * The JSON body of POST /api/v1/transfers. The amount goes back out as the exact decimal string; an empty
 * reference is left out rather than sent as "".
 */
export function transferRequest({ sourceAccountId, destinationAccountId, amount, reference = '' }) {
  return deepFreeze({
    sourceAccountId,
    destinationAccountId,
    amount: toDecimalString(amount),
    currency: amount.currency,
    ...(reference.trim() === '' ? {} : { reference: reference.trim() }),
  });
}

export function transferFromApi(json) {
  const { id, status, sourceAccountId, destinationAccountId, amount, currency, reference = null, createdAt } = json ?? {};
  return deepFreeze({ id, status, sourceAccountId, destinationAccountId, amount: money(amount, currency), reference, createdAt });
}
