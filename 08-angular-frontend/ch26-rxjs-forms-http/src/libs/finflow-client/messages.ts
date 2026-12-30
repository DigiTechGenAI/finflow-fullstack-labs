// What a screen tells the user about a failed call. One switch over every kind of result: when a new kind is
// added to Result, this function stops compiling until someone decides what users see for it.
import type { Failure } from './results.ts';
import { assertNever } from './results.ts';

/** null means "show nothing": the user moved on, so the answer no longer matters. */
export function failureMessage(failure: Failure, what: string): string | null {
  switch (failure.kind) {
    case 'cancelled':
      return null;
    case 'timeout':
      return `${what} took too long. Check your connection and try again.`;
    case 'network':
      return `We could not reach FinFlow. Check your connection and try again.`;
    case 'problem': {
      const reference = failure.problem.traceId ? ` If you contact us, quote reference ${failure.problem.traceId}.` : '';
      return failure.status === 503 || failure.problem.code === 'concurrent-update'
        ? `FinFlow is busy. Try again in a moment.${reference}`
        : `${what} could not be completed.${reference}`;
    }
    case 'http':
    case 'bad-response':
      return `Something went wrong on our side. Try again later.`;
    default:
      return assertNever(failure);
  }
}
