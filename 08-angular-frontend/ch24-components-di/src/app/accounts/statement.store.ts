// One statement panel's state. Not providedIn root: each component that lists StatementStore in its `providers`
// gets its own instance, created with the component and destroyed with it (hierarchical injection).
import { DestroyRef, Injectable, PendingTasks, inject, signal } from '@angular/core';
import { createLatest, withRunningBalance, type Account, type StatementLine } from '@finflow/client';
import { FINFLOW_CLIENT } from '../core/finflow';
import type { LoadState } from '../core/load-state';

@Injectable()
export class StatementStore {
  private readonly client = inject(FINFLOW_CLIENT);
  private readonly pendingTasks = inject(PendingTasks);
  /** Chapter 22's "latest wins": each new load aborts the previous one's signal. */
  private readonly latest = createLatest();
  private readonly current = signal<LoadState<ReadonlyArray<StatementLine>>>({ status: 'idle' });
  readonly state = this.current.asReadonly();

  constructor() {
    // When the component that owns this store is destroyed, abort whatever is still loading: starting an empty
    // task through `latest` aborts the previous task's signal.
    inject(DestroyRef).onDestroy(() => this.latest(() => undefined));
  }

  async show(account: Account): Promise<void> {
    this.current.set({ status: 'loading' });
    const done = this.pendingTasks.add();
    try {
      const result = await this.latest(async (signal) => {
        const page = await this.client.getStatementPage(account.id, { signal });
        return signal.aborted ? null : page;          // a newer load started, or the panel was destroyed
      });
      if (result === null) return;
      this.current.set(result.kind === 'ok'
        ? { status: 'loaded', value: withRunningBalance(result.value.entries, account.balance) }
        : { status: 'failed', failure: result });
    } finally {
      done();
    }
  }
}
