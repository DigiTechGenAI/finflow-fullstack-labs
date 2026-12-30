// Every way a call to the API can end, as one discriminated union: the `kind` field says which case it is,
// and TypeScript narrows the rest of the object from it. Code that handles results switches on `kind`, and
// assertNever makes a forgotten case a compile error (Chapter 23, section 23.5.3).
import type { Problem } from './problems.ts';

export type Ok<T> = Readonly<{ kind: 'ok'; status: number; value: T; attempts: number }>;
export type ProblemResult = Readonly<{ kind: 'problem'; status: number; problem: Problem; retryAfterSeconds: number | null; attempts: number }>;
export type HttpErrorResult = Readonly<{ kind: 'http'; status: number; attempts: number }>;
export type BadResponse = Readonly<{ kind: 'bad-response'; status: number | null; attempts: number }>;
export type Timeout = Readonly<{ kind: 'timeout'; attempts: number }>;
export type NetworkFailure = Readonly<{ kind: 'network'; attempts: number }>;
export type Cancelled = Readonly<{ kind: 'cancelled'; attempts: number }>;

export type Result<T> = Ok<T> | ProblemResult | HttpErrorResult | BadResponse | Timeout | NetworkFailure | Cancelled;
export type Failure = Exclude<Result<never>, Ok<never>>;
export type ResultKind = Result<unknown>['kind'];

/** Reached only if a case was forgotten: the argument's type is `never` when every case has been handled. */
export function assertNever(value: never): never {
  throw new Error(`Unhandled case: ${JSON.stringify(value)}`);
}
