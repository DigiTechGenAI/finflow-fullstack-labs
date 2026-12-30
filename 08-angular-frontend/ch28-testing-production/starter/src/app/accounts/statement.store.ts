// One account's statement. Not providedIn root: the component that lists StatementStore in its `providers` gets
// its own instance, destroyed with it. Chapter 25: a resource() loads the first page and follows the account.
// Chapter 27 (scenario 4): the rest of the history comes a page at a time with the API's cursor (keyset paging).
// Nothing is ever fetched in full, and a page that answers after the account changed is thrown away.
import { DestroyRef, Injectable, computed, effect, inject, linkedSignal, resource, signal, untracked } from '@angular/core';
import { withRunningBalance, type Account, type Failure, type StatementEntry, type StatementLine } from '@finflow/client';
import { FINFLOW_CLIENT } from '../core/finflow';
import type { LoadState } from '../core/load-state';

/** What the store knows about the pages after the first. */
export type MoreState = Readonly<{
  /** The cursor for the next page; null when the API said there is nothing older. */
  nextCursor: string | null;
  loading: boolean;
  failure: Failure | null;
  /** How many entries the last page added: the number the live region announces. */
  added: number;
}>;

type Loaded = Readonly<{ account: Account; entries: ReadonlyArray<StatementEntry> }> & MoreState;

@Injectable()
export class StatementStore {
  private readonly client = inject(FINFLOW_CLIENT);
  /** Where the account comes from: set once by the component, read reactively by the resource. */
  private readonly source = signal<(() => Account) | null>(null);
  private readonly account = computed(() => this.source()?.());
  /** The request for the next page, if one is in flight. */
  private pending: AbortController | null = null;

  private readonly firstPage = resource({
    params: () => this.account(),                       // undefined: nothing to load yet ('idle')
    loader: async ({ params: account, abortSignal }) => {
      const result = await this.client.getStatementPage(account.id, { signal: abortSignal });
      return { account, result };
    },
  });

  /**
   * The first page's entries plus every page loaded since, and where loading stands. One signal, so one set()
   * changes both together; it starts again whenever the first page does.
   */
  private readonly loaded = linkedSignal<Loaded | null>(() => {
    const first = this.firstPage.hasValue() ? this.firstPage.value() : undefined;
    if (first === undefined || first.result.kind !== 'ok') return null;
    return { account: first.account, entries: first.result.value.entries, nextCursor: first.result.value.nextCursor,
             loading: false, failure: null, added: 0 };
  });

  constructor() {
    // A new account (or none): whatever page is still loading belongs to the old one. Abort it.
    effect(() => {
      this.account();
      untracked(() => this.abortPending());
    });
    inject(DestroyRef).onDestroy(() => this.abortPending());
  }

  /** The same LoadState union as every other store, so templates handle the same four cases. */
  readonly state = computed<LoadState<ReadonlyArray<StatementLine>>>(() => {
    switch (this.firstPage.status()) {
      case 'idle':
        return { status: 'idle' };
      case 'loading':
      case 'reloading':
        return { status: 'loading' };
      case 'error':                                    // the loader threw: the client never does, so a bug
        return { status: 'failed', failure: { kind: 'bad-response', status: null, attempts: 0 } };
      case 'resolved':
      case 'local': {
        const first = this.firstPage.value();
        if (first === undefined) return { status: 'idle' };
        if (first.result.kind !== 'ok') return { status: 'failed', failure: first.result };
        const loaded = this.loaded();
        return loaded === null
          ? { status: 'idle' }
          : { status: 'loaded', value: withRunningBalance(loaded.entries, loaded.account.balance) };
      }
    }
  });

  readonly moreState = computed<MoreState>(() => {
    const loaded = this.loaded();
    return loaded === null
      ? { nextCursor: null, loading: false, failure: null, added: 0 }
      : { nextCursor: loaded.nextCursor, loading: loaded.loading, failure: loaded.failure, added: loaded.added };
  });

  /** Load the statement of whatever account `account` returns now, and again whenever it changes. */
  follow(account: () => Account): void {
    this.source.set(account);
  }

  /** Ask for the next (older) page. Does nothing while one is loading, or when there is no next page. */
  async loadMore(): Promise<void> {
    const loaded = this.loaded();
    if (loaded === null || loaded.nextCursor === null || loaded.loading) return;
    const controller = new AbortController();
    this.pending = controller;
    this.loaded.set({ ...loaded, loading: true, failure: null, added: 0 });

    const result = await this.client.getStatementPage(loaded.account.id, { cursor: loaded.nextCursor, signal: controller.signal });

    // Answered after the account changed, or after the screen went away: it is not this list's page any more.
    if (controller.signal.aborted || this.loaded()?.account.id !== loaded.account.id) return;
    this.pending = null;
    if (result.kind !== 'ok') {
      this.loaded.set({ ...loaded, loading: false, failure: result, added: 0 });
      return;
    }
    // Keyset paging cannot repeat a row, but a list that grows must never show one twice if it did.
    const seen = new Set(loaded.entries.map((e) => e.entryId));
    const fresh = result.value.entries.filter((e) => !seen.has(e.entryId));
    this.loaded.set({ account: loaded.account, entries: [...loaded.entries, ...fresh], nextCursor: result.value.nextCursor,
                      loading: false, failure: null, added: fresh.length });
  }

  private abortPending(): void {
    this.pending?.abort();
    this.pending = null;
  }
}
