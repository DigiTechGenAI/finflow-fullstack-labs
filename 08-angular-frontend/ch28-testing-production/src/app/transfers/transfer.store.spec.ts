// Chapter 26. One transfer from review to outcome: one request per confirm, one key per transfer, and an unclear
// outcome that is checked again with the same key.
import { TestBed } from '@angular/core/testing';
import { fromMinor, problemFromApi, transferFromApi, type Failure, type FinflowClient, type Result } from '@finflow/client';
import type { SentTransfer } from '@finflow/client';
import { fakeClient, later, ok, provideFakeFinflow, recorded, recordedAccounts, riskCheckDown, timeout } from '../../testing/fakes';
import { TransferStore, type Draft } from './transfer.store';
import { eventually } from '../../testing/eventually';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const [usd] = recordedAccounts();
const DRAFT: Draft = {
  from: usd!, to: { id: 'bbbbbbbb-0000-4000-8000-000000000001', label: 'Ben', currency: 'USD' },
  amount: fromMinor(2550n, 'USD'), reference: 'Rent share',
};
const created = ok({ transfer: transferFromApi(recorded('transfer-created').body), replayed: false });
const replayed = ok({ transfer: transferFromApi(recorded('transfer-replayed').body), replayed: true });
const problem = (status: number, body: object): Failure =>
  ({ kind: 'problem', status, attempts: 1, retryAfterSeconds: null, problem: problemFromApi(body) });

function setUp(postTransfer?: FinflowClient['postTransfer']) {
  const client = fakeClient(postTransfer ? { postTransfer } : {});
  TestBed.configureTestingModule({ providers: [...provideFakeFinflow(client), TransferStore] });
  return { client, store: TestBed.inject(TransferStore) };
}

describe('TransferStore', () => {
  it('sends the reviewed transfer once, with exact amount text and a new UUID key', async () => {
    const { client, store } = setUp();
    store.review(DRAFT);
    const step = store.step();
    expect(step.name === 'review' && step.key).toMatch(UUID);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('done'));
    expect(client.postTransfer).toHaveBeenCalledWith({
      sourceAccountId: usd!.id, destinationAccountId: DRAFT.to.id, amount: '25.50', currency: 'USD', reference: 'Rent share',
    }, step.name === 'review' && step.key);
  });

  it('ignores a second confirm while the first is being sent: a double click sends one request', async () => {
    const answer = later<Result<SentTransfer>>();
    const { client, store } = setUp(() => answer.promise);
    store.review(DRAFT);
    store.confirm();
    store.confirm();
    expect(store.step().name).toBe('sending');
    answer.resolve(created);
    await eventually(() => expect(store.step().name).toBe('done'));
    expect(client.postTransfer).toHaveBeenCalledTimes(1);
  });

  it('a new review is a new transfer, with a new key', () => {
    const { store } = setUp();
    store.review(DRAFT);
    const first = store.step();
    store.edit();
    store.review(DRAFT);
    const second = store.step();
    expect(first.name === 'review' && second.name === 'review' && first.key !== second.key).toBe(true);
  });

  it('after a timeout: "unknown", and checking again sends the same key; a replay is reported as already made', async () => {
    const answers = [timeout, replayed];
    const { client, store } = setUp(async () => answers.shift()!);
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('unknown'));
    store.checkAgain();
    await eventually(() => expect(store.step().name).toBe('done'));
    const [first, second] = client.postTransfer.mock.calls;
    expect(second![1]).toBe(first![1]);
    expect(second![0]).toEqual(first![0]);
    const step = store.step();
    expect(step.name === 'done' && step.replayed).toBe(true);
  });

  it('treats a 503 after the client\'s retries as unknown, not as a refusal', async () => {
    const { store } = setUp(async () => riskCheckDown);
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('unknown'));
  });

  it.each([
    ['the web server\'s 504 Problem (the API was too slow)', problem(504, { type: 'https://finflow.example/problems/gateway-timeout', status: 504 })],
    ['the web server\'s 502 Problem (the API could not be reached)', problem(502, { type: 'https://finflow.example/problems/gateway-unreachable', status: 502 })],
    ['an HTML 504 page from some other proxy', { kind: 'http', status: 504, attempts: 1 } as Failure],
  ])('Chapter 28, scenario 10: %s is unknown, never "not made"', async (_, failure) => {
    const { store } = setUp(async () => failure);
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('unknown'));
  });

  it('puts the API\'s field errors on the form fields', async () => {
    const { store } = setUp(async () => problem(400, {
      type: 'https://finflow.example/problems/validation-error', title: 'Invalid request', status: 400,
      errors: [{ field: 'amount', message: 'must be a plain decimal such as 250.00' }, { field: 'reference', message: 'size must be between 0 and 140' }],
    }));
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('edit'));
    expect(store.serverErrors()).toEqual({ amount: 'must be a plain decimal such as 250.00.', reference: 'size must be between 0 and 140.' });
  });

  it('puts a business rule on the field to change', async () => {
    const { store } = setUp(async () => problem(422, {
      type: 'https://finflow.example/problems/insufficient-funds', title: 'Business rule violated', status: 422,
      detail: `Account ${usd!.id} has insufficient funds for this transfer.`,
    }));
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('edit'));
    expect(store.serverErrors()).toEqual({ amount: 'There is not enough money in this account for this transfer.' });
  });

  it('reports a declined transfer as not made, with the reference to quote', async () => {
    const { store } = setUp(async () => problem(422, {
      type: 'https://finflow.example/problems/transfer-declined', title: 'Business rule violated', status: 422,
      detail: 'The transfer was declined.', traceId: '0934af0f29a9e79473fefecf152e943b',
    }));
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(store.step().name).toBe('rejected'));
    const step = store.step();
    expect(step.name === 'rejected' && step.message)
      .toBe('FinFlow declined this transfer. No money was moved. If you contact us, quote reference 0934af0f29a9e79473fefecf152e943b.');
  });

  it('reloads the balances after a transfer', async () => {
    const { client, store } = setUp();
    store.review(DRAFT);
    store.confirm();
    await eventually(() => expect(client.getAccounts).toHaveBeenCalledTimes(1));
  });
});
