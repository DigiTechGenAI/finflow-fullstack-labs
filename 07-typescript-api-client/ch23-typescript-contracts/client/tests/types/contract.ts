// Compile-time contract check (Chapter 23, section 23.6). Nothing here runs: `tsc` either accepts this file
// or fails, and `npm run typecheck` (part of `npm test`) fails with it.
//
// src/wire.ts is written by hand; src/generated/types.gen.ts is generated from contract/openapi.json, which the
// Java build checks against the running API. Equal<A, B> is true only when A and B are the same type, so if
// either side changes alone (a field renamed, made optional, a status added) one of these lines stops compiling.
import type * as Generated from '../../src/generated/types.gen.ts';
import type * as Wire from '@finflow/client';  // src/wire.ts, re-exported (or the starter's)

type Equal<A, B> = (<T>() => T extends A ? 1 : 2) extends (<T>() => T extends B ? 1 : 2) ? true : false;
type Expect<T extends true> = T;

export type ContractChecks = [
  Expect<Equal<Wire.AccountDto, Generated.AccountResponse>>,
  Expect<Equal<Wire.StatementEntryDto, Generated.StatementEntry>>,
  Expect<Equal<Wire.TransactionPageDto, Generated.TransactionPageResponse>>,
  Expect<Equal<Wire.CurrencyLimitDto, Generated.CurrencyLimit>>,
  Expect<Equal<Wire.TransferPolicyDto, Generated.TransferPolicyResponse>>,
  Expect<Equal<Wire.CreateTransferRequestDto, Generated.CreateTransferRequest>>,
  Expect<Equal<Wire.TransferDto, Generated.TransferResponse>>,
  Expect<Equal<Wire.FieldErrorDto, Generated.FieldError>>,
  Expect<Equal<Wire.ProblemDetailsDto, Generated.ProblemDetails>>,
  // The statuses POST /transfers can answer with, from the contract: if the API adds one, decide what it means.
  Expect<Equal<keyof Generated.CreateTransferResponses, 201>>,
  Expect<Equal<keyof Generated.CreateTransferErrors, 400 | 401 | 403 | 404 | 409 | 422 | 500 | 503>>,
];
