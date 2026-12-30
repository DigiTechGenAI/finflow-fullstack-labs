import { EnvironmentInjector, createEnvironmentInjector, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { toDecimalString, type Account, type Result, type StatementPage } from '@finflow/client';
import { StatementStore } from './statement.store';
import { SessionStore } from '../core/session';
import { ASHA_EUR, ASHA_USD, fakeClient, later, provideFakeFinflow, recordedAccounts, riskCheckDown, unauthenticated } from '../../testing/fakes';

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
    await vi.waitFor(() => expect(store.state().status).toBe('loaded'));
    const state = store.state();
    if (state.status !== 'loaded') throw new Error('not loaded');
    expect(state.value.map((line) => [toDecimalString(line.entry.amount), toDecimalString(line.balanceAfter)])).toEqual([
      ['25.00', '100.00'], ['75.00', '125.00'], ['50.00', '50.00'], ['12.50', '0.00'], ['12.50', '12.50'],
    ]);
  });

  it('a new account aborts the load in flight, and its late answer is never shown', async () => {
    const { client, calls } = heldStatements();
    const { store, account } = storeWith(client);
    await vi.waitFor(() => expect(calls).toHaveLength(1));
    expect(store.state().status).toBe('loading');
    account.set(eur);
    await vi.waitFor(() => expect(calls).toHaveLength(2));
    expect(calls.map((c) => [c.id, c.signal?.aborted])).toEqual([[ASHA_USD, true], [ASHA_EUR, false]]);

    calls[1]?.answer.resolve({ kind: 'ok', status: 200, attempts: 1, value: { entries: [], nextCursor: null } });
    await vi.waitFor(() => expect(store.state()).toEqual({ status: 'loaded', value: [] }));
    calls[0]?.answer.resolve({ kind: 'ok', status: 200, attempts: 1, value: { entries: [], nextCursor: 'late' } });
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(store.state()).toEqual({ status: 'loaded', value: [] });
  });

  it('when its injector is destroyed, the load still in flight is aborted', async () => {
    const { client, calls } = heldStatements();
    const { destroy } = storeWith(client);
    await vi.waitFor(() => expect(calls).toHaveLength(1));
    expect(calls[0]?.signal?.aborted).toBe(false);
    destroy();
    expect(calls[0]?.signal?.aborted).toBe(true);
  });

  it('keeps a failure for the screen to explain', async () => {
    const { store } = storeWith(fakeClient({ getStatementPage: async () => riskCheckDown }));
    await vi.waitFor(() => expect(store.state()).toEqual({ status: 'failed', failure: riskCheckDown }));
  });

  it('a 401 ends the session', async () => {
    storeWith(fakeClient({ getStatementPage: async () => unauthenticated }));
    await vi.waitFor(() => expect(TestBed.inject(SessionStore).session().status).toBe('anonymous'));
  });
});
