import { TestBed } from '@angular/core/testing';
import { AccountsStore } from './accounts.store';
import { ASHA_EUR, ASHA_USD, fakeClient, later, ok, provideFakeFinflow, recordedAccounts, timeout } from '../../testing/fakes';
import type { Account, Result } from '@finflow/client';

function setUp(client = fakeClient()) {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
  return { client, store: TestBed.inject(AccountsStore) };
}

describe('AccountsStore', () => {
  it('loads the accounts once, however many callers ask', async () => {
    const { client, store } = setUp();
    await Promise.all([store.load(), store.load(), store.load()]);
    await store.load();
    expect(client.getAccounts).toHaveBeenCalledTimes(1);
    const state = store.state();
    expect(state.status === 'loaded' && state.value.map((a) => a.accountNumber)).toEqual(['FF00ASHA0001', 'FF00ASHA0002']);
  });

  it('is loading while the request is in flight', async () => {
    const answer = later<Result<ReadonlyArray<Account>>>();
    const { store } = setUp(fakeClient({ getAccounts: () => answer.promise }));
    const done = store.load();
    expect(store.state().status).toBe('loading');
    answer.resolve(ok(recordedAccounts()));
    await done;
    expect(store.state().status).toBe('loaded');
  });

  it('keeps the failure for the screen to explain, and tries again on the next load', async () => {
    const client = fakeClient({ getAccounts: async () => timeout });
    const { store } = setUp(client);
    await store.load();
    expect(store.state()).toEqual({ status: 'failed', failure: timeout });
    await store.load();
    expect(client.getAccounts).toHaveBeenCalledTimes(2);
  });

  it('selects the first account after loading, and any account after that', async () => {
    const { store } = setUp();
    await store.load();
    expect(store.selectedAccount()?.id).toBe(ASHA_USD);
    store.select(ASHA_EUR);
    expect(store.selectedAccount()?.accountNumber).toBe('FF00ASHA0002');
  });

  it('exposes read-only state: components cannot set it', () => {
    const { store } = setUp();
    expect('set' in store.state).toBe(false);
  });
});
