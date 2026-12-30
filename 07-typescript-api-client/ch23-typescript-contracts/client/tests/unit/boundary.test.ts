// Chapter 23: types are checked by tsc and then erased. Node runs this file by stripping its types, exactly as
// it runs src/. These tests show what that means at run time: a type annotation or an `as` cast checks nothing,
// and the decoders are what stand between the network and the rest of the client.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  accountsFromApi, createClient, failureMessage, PROBLEM_CODES, problemFromApi, toDecimalString, transferFromApi,
  type AccountDto, type Failure, type ResultKind, type TransferDto,
} from '@finflow/client';
import { responses } from '../fixtures/recorded.mjs';

const drifted = [{ id: 'acc-1', accountNumber: 'FF-1', currency: 'USD', status: 'ACTIVE', balance: 97.5 }];

test('a cast is not a check: JSON with a numeric balance passes "as AccountDto[]" and is wrong later', () => {
  const cast = drifted as unknown as AccountDto[];  // compiles: the compiler takes our word for it
  const balance = cast[0]?.balance;
  assert.equal(typeof balance, 'number');          // the type said string; nothing checked
  assert.equal(balance + '0', '97.50');             // and string code now does arithmetic by accident
});

test('the decoder checks at run time: the same JSON is refused where it enters', () => {
  assert.throws(() => accountsFromApi(drifted), { name: 'DecodeError', message: 'Account field balance must be a string' });
  assert.throws(() => accountsFromApi([{ ...drifted[0], balance: '97.50', status: 'DORMANT' }]),
    { name: 'DecodeError', message: 'Account field status must be one of ACTIVE, FROZEN, CLOSED' });
  assert.throws(() => accountsFromApi({ items: [] }), { name: 'DecodeError', message: 'Accounts must be an array' });
});

test('a renamed field is caught at the boundary, not three screens later', () => {
  const body: Record<string, unknown> = { ...(responses['transfer-created'].body as object) };
  body['transferAmount'] = body['amount'];
  delete body['amount'];
  assert.throws(() => transferFromApi(body), { name: 'DecodeError', message: 'Transfer field amount must be a string' });
});

test('every response recorded from the API has exactly the fields the contract types say', () => {
  const transferKeys: Array<keyof TransferDto> =
    ['id', 'status', 'sourceAccountId', 'destinationAccountId', 'amount', 'currency', 'reference', 'createdAt'];
  const accountKeys: Array<keyof AccountDto> = ['id', 'accountNumber', 'currency', 'status', 'balance'];
  for (const name of ['transfer-created', 'transfer-replayed'] as const) {
    assert.deepEqual(Object.keys(responses[name].body as object).toSorted(), transferKeys.toSorted(), name);
  }
  for (const account of responses.accounts.body as Array<Record<string, unknown>>) {
    assert.deepEqual(Object.keys(account).toSorted(), accountKeys.toSorted());
  }
  const transfer = transferFromApi(responses['transfer-created'].body);
  assert.equal(toDecimalString(transfer.amount), (responses['transfer-created'].body as TransferDto).amount);
});

test('every problem code recorded from the API is in the ProblemCode list', () => {
  const recorded = Object.values(responses).filter((r) => r.status >= 400).map((r) => problemFromApi(r.body));
  assert.ok(recorded.length >= 4);
  for (const problem of recorded) {
    assert.notEqual(problem.code, 'other', problem.type ?? '');
    assert.ok((PROBLEM_CODES as ReadonlyArray<string>).includes(problem.code));
  }
});

test('every kind of failure has a message, and a cancelled call shows none', () => {
  const problem = problemFromApi(responses['transfer-risk-check-unavailable'].body);
  const failures: Record<Exclude<ResultKind, 'ok'>, Failure> = {
    problem: { kind: 'problem', status: 503, problem, retryAfterSeconds: 2, attempts: 3 },
    http: { kind: 'http', status: 502, attempts: 1 },
    'bad-response': { kind: 'bad-response', status: 200, attempts: 1 },
    timeout: { kind: 'timeout', attempts: 3 },
    network: { kind: 'network', attempts: 3 },
    cancelled: { kind: 'cancelled', attempts: 1 },
  };
  const messages = Object.fromEntries(Object.entries(failures).map(([kind, f]) => [kind, failureMessage(f, 'Your transfer')]));
  assert.equal(messages['cancelled'], null);
  assert.match(String(messages['problem']), /^FinFlow is busy\. Try again in a moment\. If you contact us, quote reference [0-9a-f]{32}\.$/);
  for (const kind of ['http', 'bad-response', 'timeout', 'network']) assert.equal(typeof messages[kind], 'string', kind);
});

test('JSON that is not what the contract says becomes "bad-response", never a half-typed value', async () => {
  const fetch: typeof globalThis.fetch = async () => new Response(JSON.stringify(drifted), {
    status: 200, headers: { 'Content-Type': 'application/json' },
  });
  const client = createClient({ baseUrl: 'https://finflow.example', fetch });
  const result = await client.getAccounts();
  assert.deepEqual(result, { kind: 'bad-response', status: 200, attempts: 1 });
});
