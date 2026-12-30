import { EnvironmentInjector, createEnvironmentInjector, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { toDecimalString, type Account, type Result, type StatementPage } from '@finflow/client';
import { StatementStore } from './statement.store';
import { ASHA_EUR, ASHA_USD, fakeClient, later, ok, provideFakeFinflow, recordedAccounts, riskCheckDown, statementPage as page, timeout } from '../../testing/fakes';
import { eventually } from '../../testing/eventually';

const [usd, eur] = recordedAccounts() as [Account, Account];

/** A StatementStore in its own injector, as a component's `providers` would create it, following `account`. */
function storeWith(client = fakeClient()) {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
  const injector = createEnvironmentInjector([StatementStore], TestBed.inject(EnvironmentInjector));
  const account = signal(usd);
  const store = injector.get(StatementStore);
  store.follow(account);
  return { client, store, account, destroy: () => injector.destroy() };
}

/** A fake statement endpoint whose answers the test releases, and which records each request's signal. */
function heldStatements() {
  const calls: Array<{ id: string; signal: AbortSignal | undefined; answer: ReturnType<typeof later<Result<StatementPage>>> }> = [];
  const client = fakeClient({
    getStatementPage: (id, options) => {
      const answer = later<Result<StatementPage>>();
      calls.push({ id, signal: options?.signal, answer });
      return answer.promise;
    },
  });
  return { client, calls };
}

describe('StatementStore (resource)', () => {
  it('shows the statement with the balance after each entry, newest first', async () => {
    const { store } = storeWith();
    await eventually(() => expect(store.state().status).toBe('loaded'));
    const state = store.state();
    if (state.status !== 'loaded') throw new Error('not loaded');
    expect(state.value.map((line) => [toDecimalString(line.entry.amount), toDecimalString(line.balanceAfter)])).toEqual([
      ['25.00', '100.00'], ['75.00', '125.00'], ['50.00', '50.00'], ['12.50', '0.00'], ['12.50', '12.50'],
    ]);
  });

  it('a new account aborts the load in flight, and its late answer is never shown', async () => {
    const { client, calls } = heldStatements();
    const { store, account } = storeWith(client);
    await eventually(() => expect(calls).toHaveLength(1));
    expect(store.state().status).toBe('loading');
    account.set(eur);
    await eventually(() => expect(calls).toHaveLength(2));
    expect(calls.map((c) => [c.id, c.signal?.aborted])).toEqual([[ASHA_USD, true], [ASHA_EUR, false]]);

    calls[1]?.answer.resolve({ kind: 'ok', status: 200, attempts: 1, value: { entries: [], nextCursor: null } });
    await eventually(() => expect(store.state()).toEqual({ status: 'loaded', value: [] }));
    calls[0]?.answer.resolve({ kind: 'ok', status: 200, attempts: 1, value: { entries: [], nextCursor: 'late' } });
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(store.state()).toEqual({ status: 'loaded', value: [] });
  });

  it('when its injector is destroyed, the load still in flight is aborted', async () => {
    const { client, calls } = heldStatements();
    const { destroy } = storeWith(client);
    await eventually(() => expect(calls).toHaveLength(1));
    expect(calls[0]?.signal?.aborted).toBe(false);
    destroy();
    expect(calls[0]?.signal?.aborted).toBe(true);
  });

  it('keeps a failure for the screen to explain', async () => {
    const { store } = storeWith(fakeClient({ getStatementPage: async () => riskCheckDown }));
    await eventually(() => expect(store.state()).toEqual({ status: 'failed', failure: riskCheckDown }));
  });
});

const loadedLines = (store: StatementStore) => {
  const state = store.state();
  if (state.status !== 'loaded') throw new Error(`not loaded: ${state.status}`);
  return state.value;
};

describe('StatementStore: older pages (Chapter 27, scenario 4)', () => {
  it('Load more asks with the cursor the API gave, appends the page, and stops when there is no next cursor', async () => {
    const client = fakeClient({
      getStatementPage: async (_id, options) =>
        ok(options?.cursor === undefined ? page(0, 20, 'c-20') : options.cursor === 'c-20' ? page(20, 20, 'c-40') : page(40, 5, null)),
    });
    const { store } = storeWith(client);
    await eventually(() => expect(store.state().status).toBe('loaded'));
    expect(store.moreState()).toEqual({ nextCursor: 'c-20', loading: false, failure: null, added: 0 });

    await store.loadMore();
    expect(loadedLines(store)).toHaveLength(40);
    expect(store.moreState()).toEqual({ nextCursor: 'c-40', loading: false, failure: null, added: 20 });
    await store.loadMore();
    expect(loadedLines(store)).toHaveLength(45);
    expect(store.moreState()).toEqual({ nextCursor: null, loading: false, failure: null, added: 5 });

    await store.loadMore();                                   // nothing older: no request
    expect(client.getStatementPage.mock.calls.map(([, options]) => options?.cursor)).toEqual([undefined, 'c-20', 'c-40']);
  });

  it('the running balance carries on across pages, from the account balance down', async () => {
    const client = fakeClient({
      getStatementPage: async (_id, options) => ok(options?.cursor === undefined ? page(0, 2, 'next') : page(2, 2, null)),
    });
    const { store } = storeWith(client);
    await eventually(() => expect(store.state().status).toBe('loaded'));
    await store.loadMore();
    // usd.balance is 100.00; each entry is a 1.00 debit, so the balance after each older one is 1.00 higher.
    expect(loadedLines(store).map((line) => toDecimalString(line.balanceAfter))).toEqual(['100.00', '101.00', '102.00', '103.00']);
  });

  it('a second click while a page is loading sends nothing', async () => {
    const { client, calls } = heldStatements();
    const { store } = storeWith(client);
    await eventually(() => expect(calls).toHaveLength(1));
    calls[0]?.answer.resolve(ok(page(0, 20, 'c-20')));
    await eventually(() => expect(store.state().status).toBe('loaded'));

    const first = store.loadMore();
    void store.loadMore();
    expect(calls).toHaveLength(2);
    expect(store.moreState().loading).toBe(true);
    calls[1]?.answer.resolve(ok(page(20, 3, null)));
    await first;
    expect(loadedLines(store)).toHaveLength(23);
  });

  it('switching account aborts the older page in flight, and its late answer never joins the new account', async () => {
    const { client, calls } = heldStatements();
    const { store, account } = storeWith(client);
    await eventually(() => expect(calls).toHaveLength(1));
    calls[0]?.answer.resolve(ok(page(0, 20, 'c-20')));
    await eventually(() => expect(store.state().status).toBe('loaded'));

    const usdMore = store.loadMore();
    expect(calls[1]?.id).toBe(ASHA_USD);
    account.set(eur);
    TestBed.tick();                                           // let the store see the new account
    await eventually(() => expect(calls).toHaveLength(3));
    expect(calls[1]?.signal?.aborted).toBe(true);

    calls[2]?.answer.resolve(ok(page(100, 2, null, ASHA_EUR)));
    await eventually(() => expect(loadedLines(store)).toHaveLength(2));
    calls[1]?.answer.resolve(ok(page(20, 20, 'c-40')));       // the USD page answers late anyway
    await usdMore;
    expect(loadedLines(store).map((line) => line.entry.amount.currency)).toEqual(['EUR', 'EUR']);
    expect(store.moreState()).toEqual({ nextCursor: null, loading: false, failure: null, added: 0 });
  });

  it('a failed page keeps the rows already shown, says why, and can be tried again', async () => {
    let fail = true;
    const client = fakeClient({
      getStatementPage: async (_id, options) =>
        options?.cursor === undefined ? ok(page(0, 20, 'c-20')) : fail ? timeout : ok(page(20, 1, null)),
    });
    const { store } = storeWith(client);
    await eventually(() => expect(store.state().status).toBe('loaded'));
    await store.loadMore();
    expect(loadedLines(store)).toHaveLength(20);
    expect(store.moreState()).toEqual({ nextCursor: 'c-20', loading: false, failure: timeout, added: 0 });
    fail = false;
    await store.loadMore();
    expect(loadedLines(store)).toHaveLength(21);
    expect(store.moreState().failure).toBeNull();
  });

  it('an entry the list already has is never shown twice', async () => {
    const client = fakeClient({
      getStatementPage: async (_id, options) => ok(options?.cursor === undefined ? page(0, 3, 'c-2') : page(2, 3, null)),
    });
    const { store } = storeWith(client);
    await eventually(() => expect(store.state().status).toBe('loaded'));
    await store.loadMore();
    expect(loadedLines(store).map((line) => line.entry.entryId.slice(-2))).toEqual(['00', '01', '02', '03', '04']);
    expect(store.moreState().added).toBe(2);
  });
});
