import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import type { Account, Result } from '@finflow/client';
import { AccountsStore } from './accounts.store';
import { SessionStore } from './session';
import { ASHA_EUR, fakeClient, later, ok, provideFakeFinflow, recordedAccounts, timeout, unauthenticated } from '../../testing/fakes';

function setUp(client = fakeClient()) {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
  return { client, store: TestBed.inject(AccountsStore) };
}

describe('AccountsStore', () => {
  it('loads the accounts once, however many callers ask, and every caller can await the same load', async () => {
    const answer = later<Result<ReadonlyArray<Account>>>();
    const { client, store } = setUp(fakeClient({ getAccounts: () => answer.promise }));
    const first = store.load();
    const second = store.load();
    expect(store.state().status).toBe('loading');
    answer.resolve(ok(recordedAccounts()));
    await Promise.all([first, second]);
    await store.load();
    expect(client.getAccounts).toHaveBeenCalledTimes(1);
    expect(store.find(ASHA_EUR)?.accountNumber).toBe('FF00ASHA0002');
  });

  it('keeps the failure for the screen to explain, and tries again on the next load', async () => {
    const client = fakeClient({ getAccounts: async () => timeout });
    const { store } = setUp(client);
    await store.load();
    expect(store.state()).toEqual({ status: 'failed', failure: timeout });
    await store.load();
    expect(client.getAccounts).toHaveBeenCalledTimes(2);
  });

  it('a 401 from the API ends the session and goes to the signed-out page', async () => {
    const { store } = setUp(fakeClient({ getAccounts: async () => unauthenticated }));
    await store.load();
    await TestBed.inject(Router).navigated;
    expect(TestBed.inject(SessionStore).session()).toEqual({ status: 'anonymous' });
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/signed-out'));
  });

  it('exposes read-only state: components cannot set it', () => {
    const { store } = setUp();
    expect('set' in store.state).toBe(false);
  });
});
