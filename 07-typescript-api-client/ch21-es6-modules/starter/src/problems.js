// Problem Details (RFC 9457, Chapter 13) from the API, as frozen values. The API's "detail" is written for
// developers and may contain internal IDs: it is kept for logs, never shown to users.
import { deepFreeze } from './freeze.js';

const PREFIX = 'https://finflow.example/problems/';

/** { status, code, title, traceId, errors }, where code is the part of "type" after the FinFlow prefix. */
export function problemFromApi(json) {
  const type = typeof json?.type === 'string' ? json.type : '';
  return deepFreeze({
    status: Number.isInteger(json?.status) ? json.status : null,
    code: type.startsWith(PREFIX) ? type.slice(PREFIX.length) : null,
    title: typeof json?.title === 'string' ? json.title : null,
    traceId: typeof json?.traceId === 'string' && /^[0-9a-f]{32}$/.test(json.traceId) ? json.traceId : null,
    errors: Array.isArray(json?.errors)
      ? json.errors.filter((e) => typeof e?.field === 'string' && typeof e?.message === 'string')
        .map(({ field, message }) => ({ field, message }))
      : [],
  });
}

/** Field errors grouped by field, each list sorted and without repeats: { amount: ['...'], ... }. */
export function fieldErrors(problem) {
  const grouped = Object.groupBy(problem.errors, (error) => error.field);
  return deepFreeze(Object.fromEntries(Object.entries(grouped).map(([field, errors]) =>
    [field, [...new Set(errors.map((e) => e.message))].toSorted()])));
}
