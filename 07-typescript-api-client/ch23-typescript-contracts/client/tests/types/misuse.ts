// Mistakes the types must catch (Chapter 23). Each line marked @ts-expect-error has to be a compile error:
// if a change to src/ ever lets one of them compile, `tsc` reports "Unused '@ts-expect-error' directive"
// and `npm run typecheck` fails. The other lines must compile. Nothing here is run.
import {
  add, assertNever, createClient, format, fromMinor, money, transferRequest,
  type Account, type Failure, type Money, type ProblemCode, type Result,
} from '@finflow/client';  // the package name: with the starter's tsconfig, this checks the starter instead

declare const usd: Money;
declare const account: Account;
declare const result: Result<ReadonlyArray<Account>>;

// --- Money is branded: only money() and fromMinor() make one -------------------------------------------
add(usd, money('1.00', 'USD'));
add(usd, fromMinor(100n, 'USD'));
// @ts-expect-error a plain object with the same fields is not Money
add(usd, { minor: 100n, currency: 'USD' });
// @ts-expect-error a number is never an amount
transferRequest({ sourceAccountId: 'a', destinationAccountId: 'b', amount: 97.5 });
// @ts-expect-error a decimal string must be parsed first
format('97.50');
// @ts-expect-error INR is not a FinFlow currency
fromMinor(100n, 'INR');
// @ts-expect-error minor units are a bigint, not a number
fromMinor(100, 'USD');

// --- values that leave the package are read-only, at every depth ---------------------------------------
// @ts-expect-error
account.status = 'CLOSED';
// @ts-expect-error
usd.minor = 0n;

// --- optional options really are optional, and nothing else ---------------------------------------------
createClient({ baseUrl: 'https://finflow.example' });
// @ts-expect-error exactOptionalPropertyTypes: "may be absent" is not "may be undefined"
createClient({ baseUrl: 'https://finflow.example', timeoutMs: undefined });
// @ts-expect-error a misspelt option is an error, not ignored
createClient({ baseUrl: 'https://finflow.example', timeoutMS: 5000 });

// --- results are narrowed by kind ------------------------------------------------------------------------
if (result.kind === 'ok') {
  const accounts: ReadonlyArray<Account> = result.value;
  // noUncheckedIndexedAccess: the first account may not exist
  // @ts-expect-error
  const first: Account = accounts[0];
  void first;
}
// @ts-expect-error a failure has no value
void result.value;

// --- an exhaustive switch: forgetting a case is a compile error -----------------------------------------
export function forgetsCancelled(failure: Failure): string {
  switch (failure.kind) {
    case 'timeout': case 'network': return 'try again';
    case 'problem': return failure.problem.code;
    case 'http': case 'bad-response': return 'our fault';
    // @ts-expect-error 'cancelled' is not handled, so failure is not `never` here
    default: return assertNever(failure);
  }
}

// --- problem codes are a closed list --------------------------------------------------------------------
const known: ProblemCode = 'insufficient-funds';
// @ts-expect-error a misspelt code
const misspelt: ProblemCode = 'insufficent-funds';
void known; void misspelt;
