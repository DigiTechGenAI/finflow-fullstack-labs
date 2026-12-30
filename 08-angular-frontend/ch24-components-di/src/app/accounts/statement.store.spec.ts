import { createEnvironmentInjector, EnvironmentInjector } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { toDecimalString, type Result, type StatementPage } from '@finflow/client';
import { StatementStore } from './statement.store';
import { ASHA_EUR, ASHA_USD, fakeClient, later, provideFakeFinflow, recordedAccounts, riskCheckDown } from '../../testing/fakes';

/** A StatementStore in its own injector, as a component's `providers` would create it, and a way to destroy it. */
function storeWith(client = fakeClient()) {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
  const injector = createEnvironmentInjector([StatementStore], TestBed.inject(EnvironmentInjector));
  return { client, store: injector.get(StatementStore), destroy: () => injector.destroy() };
}
const [usd, eur] = recordedAccounts() as [ReturnType<typeof recordedAccounts>[number], ReturnType<typeof recordedAccounts>[number]];

describe('StatementStore', () => {
  it('shows the statement with the balance after each entry, newest first', async () => {
    const { store } = storeWith();
    await store.show(usd);
    const state = store.state();
    if (state.status !== 'loaded') throw new Error(`expected loaded, got ${state.status}`);
    expect(state.value.map((line) => [toDecimalString(line.entry.amount), toDecimalString(line.balanceAfter)])).toEqual([
      ['25.00', '100.00'], ['75.00', '125.00'], ['50.00', '50.00'], ['12.50', '0.00'], ['12.50', '12.50'],
    ]);
  });

  it('latest wins: switching accounts aborts the first load, and its late answer is never shown', async () => {
    const answers = new Map<string, ReturnType<typeof later<Result<StatementPage>>>>();
    const signals = new Map<string, AbortSignal | undefined>();
    const { store } = storeWith(fakeClient({
      getStatementPage: (accountId, options) => {
        signals.set(accountId, options?.signal);
        const answer = later<Result<StatementPage>>();
        answers.set(accountId, answer);
        return answer.promise;
      },
    }));
    const first = store.show(usd);
    const second = store.show(eur);
    expect(signals.get(ASHA_USD)?.aborted).toBe(true);
    expect(signals.get(ASHA_EUR)?.aborted).toBe(false);

    answers.get(ASHA_EUR)?.resolve({ kind: 'ok', status: 200, attempts: 1, value: { entries: [], nextCursor: null } });
    await second;
    answers.get(ASHA_USD)?.resolve({ kind: 'cancelled', attempts: 1 });   // what the real client reports after an abort
    await first;
    expect(store.state()).toEqual({ status: 'loaded', value: [] });
  });

  it('when its component is destroyed, the load still in flight is aborted', async () => {
    let signal: AbortSignal | undefined;
    const { store, destroy } = storeWith(fakeClient({
      getStatementPage: (_id, options) => { signal = options?.signal; return new Promise(() => {}); },
    }));
    void store.show(usd);
    expect(signal?.aborted).toBe(false);
    destroy();
    expect(signal?.aborted).toBe(true);
  });

  it('keeps a failure for the screen to explain', async () => {
    const { store } = storeWith(fakeClient({ getStatementPage: async () => riskCheckDown }));
    await store.show(usd);
    expect(store.state()).toEqual({ status: 'failed', failure: riskCheckDown });
  });

  it('is not a root service: every injector that lists it gets its own instance', () => {
    TestBed.configureTestingModule({ providers: provideFakeFinflow(fakeClient()) });
    expect(() => TestBed.inject(StatementStore)).toThrowError(/StatementStore/);
    const parent = TestBed.inject(EnvironmentInjector);
    const a = createEnvironmentInjector([StatementStore], parent).get(StatementStore);
    const b = createEnvironmentInjector([StatementStore], parent).get(StatementStore);
    expect(a).not.toBe(b);
  });
});
