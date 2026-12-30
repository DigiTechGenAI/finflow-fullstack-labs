// One account's statement. Not providedIn root: the component that lists StatementStore in its `providers` gets
// its own instance, destroyed with it. Chapter 25: a resource() replaces Chapter 24's effect + createLatest.
// When the account changes, resource() aborts the previous load's AbortSignal and ignores its answer; when the
// component is destroyed, it aborts whatever is still loading.
import { Injectable, computed, inject, resource, signal } from '@angular/core';
import { withRunningBalance, type Account, type StatementLine } from '@finflow/client';
import { FINFLOW_CLIENT } from '../core/finflow';
import type { LoadState } from '../core/load-state';
import { SessionStore, endsSession } from '../core/session';

@Injectable()
export class StatementStore {
  private readonly client = inject(FINFLOW_CLIENT);
  private readonly session = inject(SessionStore);
  /** Where the account comes from: set once by the component, read reactively by the resource. */
  private readonly source = signal<(() => Account) | null>(null);

  private readonly statement = resource({
    params: () => this.source()?.(),                    // undefined: nothing to load yet ('idle')
    loader: async ({ params: account, abortSignal }) => {
      const result = await this.client.getStatementPage(account.id, { signal: abortSignal });
      if (result.kind !== 'ok' && endsSession(result)) this.session.end();
      return { account, result };
    },
  });

  /** The same LoadState union as every other store, so templates handle the same four cases. */
  readonly state = computed<LoadState<ReadonlyArray<StatementLine>>>(() => {
    switch (this.statement.status()) {
      case 'idle':
        return { status: 'idle' };
      case 'loading':
      case 'reloading':
        return { status: 'loading' };
      case 'error':                                    // the loader threw: the client never does, so a bug
        return { status: 'failed', failure: { kind: 'bad-response', status: null, attempts: 0 } };
      case 'resolved':
      case 'local': {
        const loaded = this.statement.value();
        if (loaded === undefined) return { status: 'idle' };
        const { account, result } = loaded;
        return result.kind === 'ok'
          ? { status: 'loaded', value: withRunningBalance(result.value.entries, account.balance) }
          : { status: 'failed', failure: result };
      }
    }
  });

  /** Load the statement of whatever account `account` returns now, and again whenever it changes. */
  follow(account: () => Account): void {
    this.source.set(account);
  }
}
