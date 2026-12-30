// What the FinFlow API sends and accepts, field for field, written by hand from contract/openapi.json.
// These are the shapes on the wire: plain, mutable, strings where the API sends strings. The package never
// trusts a value of these types until a decoder (accounts.ts, statements.ts, ...) has checked it at run time.
//
// tests/types/contract.ts proves, at compile time, that each of these equals the type generated from the
// contract (src/generated/types.gen.ts). If the API's contract changes, `npm run typecheck` fails here.

export type AccountDto = {
  id: string;
  accountNumber: string;
  currency: string;
  status: 'ACTIVE' | 'FROZEN' | 'CLOSED';
  balance: string;
};

export type StatementEntryDto = {
  entryId: string;
  transferId: string;
  direction: 'DEBIT' | 'CREDIT';
  amount: string;
  currency: string;
  createdAt: string;
  counterpartyAccountId: string;
};

export type TransactionPageDto = {
  items: Array<StatementEntryDto>;
  nextCursor: string | null;
};

export type CurrencyLimitDto = {
  currency: string;
  maxSingleAmount: string;
};

export type TransferPolicyDto = {
  limits: Array<CurrencyLimitDto>;
  idempotencyKeyRetention: string;
};

export type CreateTransferRequestDto = {
  sourceAccountId: string;
  destinationAccountId: string;
  amount: string;
  currency: string;
  reference?: string;
};

export type TransferDto = {
  transferId: string;  // STARTER: written from the API's documentation page
  status: 'PENDING' | 'COMPLETED' | 'REJECTED' | 'FAILED';
  sourceAccountId: string;
  destinationAccountId: string;
  amount: string;
  currency: string;
  reference: string | null;
  createdAt: string;
};

export type FieldErrorDto = {
  field: string;
  message: string;
};

export type ProblemDetailsDto = {
  type: string;
  title: string;
  status: number;
  detail?: string;
  instance?: string;
  traceId: string;
  errors?: Array<FieldErrorDto>;
};
