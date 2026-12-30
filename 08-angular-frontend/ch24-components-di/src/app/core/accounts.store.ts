// The customer's accounts, for the whole app. One instance (providedIn: 'root'): the header and the accounts
// page read the same state, and the accounts are requested once, however many components ask.
import { Injectable, PendingTasks, computed, inject, signal } from '@angular/core';
import type { Account } from '@finflow/client';
import { FINFLOW_CLIENT } from './finflow';
import type { LoadState } from './load-state';

@Injectable({ providedIn: 'root' })
export class AccountsStore {
  private readonly client = inject(FINFLOW_CLIENT);
  /** Tells Angular a load is in progress, so that whenStable() (tests, server rendering) waits for it. */
  private readonly pendingTasks = inject(PendingTasks);
  private readonly current = signal<LoadState<ReadonlyArray<Account>>>({ status: 'idle' });
  private readonly selected = signal<string | null>(null);

  /** Read-only views: components can read the state, only the store's methods change it. */
  readonly state = this.current.asReadonly();
  readonly selectedId = this.selected.asReadonly();
  readonly selectedAccount = computed(() => {
    const state = this.current();
    const id = this.selected();
    return state.status === 'loaded' ? state.value.find((account) => account.id === id) ?? null : null;
  });

  /** Loads once. Calling it again while loading or after success does nothing; after a failure it retries. */
  async load(): Promise<void> {
    const status = this.current().status;
    if (status === 'loading' || status === 'loaded') return;
    this.current.set({ status: 'loading' });
    const done = this.pendingTasks.add();
    try {
      const result = await this.client.getAccounts();
      this.current.set(result.kind === 'ok' ? { status: 'loaded', value: result.value } : { status: 'failed', failure: result });
      if (result.kind === 'ok' && this.selected() === null) this.selected.set(result.value[0]?.id ?? null);
    } finally {
      done();
    }
  }

  select(accountId: string): void {
    this.selected.set(accountId);
  }
}
