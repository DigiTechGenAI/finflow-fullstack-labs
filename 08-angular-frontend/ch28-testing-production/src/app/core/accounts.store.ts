// The customer's accounts, for the whole app. One instance (providedIn: 'root'): the header, the accounts page and
// the route resolvers read the same state, and the accounts are requested once, however many of them ask.
// Chapter 25: which account is selected is no longer kept here. It is part of the address (/accounts/:accountId).
import { Injectable, PendingTasks, inject, signal } from '@angular/core';
import type { Account } from '@finflow/client';
import { FINFLOW_CLIENT } from './finflow';
import type { LoadState } from './load-state';

@Injectable({ providedIn: 'root' })
export class AccountsStore {
  private readonly client = inject(FINFLOW_CLIENT);
  /** Tells Angular a load is in progress, so that whenStable() (tests, server rendering) waits for it. */
  private readonly pendingTasks = inject(PendingTasks);
  private readonly current = signal<LoadState<ReadonlyArray<Account>>>({ status: 'idle' });
  private inFlight: Promise<void> | null = null;

  /** Read-only: components and resolvers read the state; only load() changes it. */
  readonly state = this.current.asReadonly();

  /**
   * Loads once. A caller that arrives while a load is running gets the same promise, so a resolver can await it.
   * After a failure, the next call tries again.
   */
  load(): Promise<void> {
    if (this.current().status === 'loaded') return Promise.resolve();
    this.inFlight ??= this.fetch().finally(() => { this.inFlight = null; });
    return this.inFlight;
  }

  /** Loads again (after a transfer): the accounts already shown stay on screen until the new answer arrives. */
  refresh(): Promise<void> {
    this.inFlight ??= this.fetch().finally(() => { this.inFlight = null; });
    return this.inFlight;
  }

  /** The loaded account with this id, or null (not loaded, or no such account). */
  find(accountId: string): Account | null {
    const state = this.current();
    return state.status === 'loaded' ? state.value.find((account) => account.id === accountId) ?? null : null;
  }

  private async fetch(): Promise<void> {
    if (this.current().status !== 'loaded') this.current.set({ status: 'loading' });
    const done = this.pendingTasks.add();
    try {
      const result = await this.client.getAccounts();
      if (result.kind === 'ok') this.current.set({ status: 'loaded', value: result.value });
      else if (this.current().status !== 'loaded') this.current.set({ status: 'failed', failure: result });
    } finally {
      done();
    }
  }
}
