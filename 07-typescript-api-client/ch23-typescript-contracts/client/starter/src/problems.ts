// Problem Details (RFC 9457) from the API, as frozen values. "detail" is for developers: never shown to users.
import { deepFreeze, type DeepReadonly } from './freeze.ts';

const PREFIX = 'https://finflow.example/problems/';

/**
 * The codes the Chapter 20 API is known to send (ApiExceptionHandler, the security handlers, the business
 * exceptions). Spring MVC's own errors get a code derived from the status, such as method-not-allowed; any code
 * not in this list arrives as 'other', with the raw type kept for logs.
 */
export const PROBLEM_CODES = [
  'validation-error', 'invalid-amount', 'invalid-cursor', 'invalid-idempotency-key',
  'authentication-required', 'authentication-unavailable', 'access-denied', 'caller-role-invalid',
  'customer-profile-missing', 'teller-scope-missing',
  'account-not-found', 'customer-not-found', 'transfer-not-found',
  'concurrent-update',
  'insufficient-funds', 'transfer-limit-exceeded', 'currency-mismatch', 'currency-not-supported',
  'same-account-transfer', 'account-not-active', 'account-closed', 'destination-account-invalid',
  'transfer-declined', 'idempotency-key-reused',
  'risk-check-unavailable', 'internal-error', 'method-not-allowed', 'unsupported-media-type',
] as const;
export type ProblemCode = typeof PROBLEM_CODES[number];

export type Problem = DeepReadonly<{
  status: number | null;
  code: ProblemCode | 'other';
  type: string | null;
  title: string | null;
  traceId: string | null;
  errors: Array<{ field: string; message: string }>;
}>;

const isRecord = (value: unknown): value is Readonly<Record<string, unknown>> =>
  value !== null && typeof value === 'object' && !Array.isArray(value);

/** Never throws: a problem body that is not what we expect is still a failure the user must hear about. */
export function problemFromApi(value: unknown): Problem {
  // STARTER: a copy, so the frozen original is not touched. JSON.parse returns any: no more casts needed.
  const json = JSON.parse(JSON.stringify(value));
  return deepFreeze({
    status: json.status,
    code: json.type.slice(PREFIX.length),
    type: json.type,
    title: json.title,
    traceId: json.traceId,
    errors: json.errors ?? [],
  });
}

/** Field errors grouped by field, each list sorted and without repeats. */
export function fieldErrors(problem: Problem): Readonly<Record<string, ReadonlyArray<string>>> {
  const grouped = Object.groupBy(problem.errors, (error) => error.field);
  return deepFreeze(Object.fromEntries(Object.entries(grouped).map(([field, errors = []]) =>
    [field, [...new Set(errors.map((e) => e.message))].toSorted()])));
}
