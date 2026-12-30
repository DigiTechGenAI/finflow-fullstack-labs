// Container for /accounts/:accountId. The router gives it the resolved Account as an input (withComponentInputBinding:
// the route's `resolve: { account }`). When the user moves from one account to another, Angular keeps this same
// component and changes the input; the store's resource() and the filter's linkedSignal follow it.
// Chapter 27: older activity a page at a time (Load more). Focus stays on the button; one polite status message says
// what changed; when the last page is in, focus moves to the sentence that replaces the button.
import { Component, ElementRef, Injector, afterNextRender, computed, inject, input, linkedSignal, viewChild } from '@angular/core';
import type { Account } from '@finflow/client';
import { FINFLOW_CONFIG } from '../core/finflow';
import { DirectionFilter, type Direction } from '../ui/direction-filter';
import { LoadFailure } from '../ui/load-failure';
import { StatementTable } from '../ui/statement-table';
import { StatementStore } from './statement.store';

const LABELS: Readonly<Record<Direction, string>> = { all: 'all entries', in: 'money in only', out: 'money out only' };

@Component({
  selector: 'ff-account-activity',
  imports: [StatementTable, LoadFailure, DirectionFilter],
  providers: [StatementStore],
  template: `
    @let state = store.state();
    @let status = state.status;
    @let more = store.moreState();
    <h2 id="activity-heading" data-page-heading tabindex="-1">
      Recent activity, {{ account().currency }} account {{ account().accountNumber }}
    </h2>
    <div [attr.aria-busy]="state.status === 'loading'">
      @switch (status) {
        @case ('idle') {}
        @case ('loading') {
          <p role="status">Loading recent activity…</p>
        }
        @case ('loaded') {
          @if (state.value.length === 0) {
            <p>No activity on {{ account().accountNumber }} yet.</p>
          } @else {
            <ff-direction-filter [value]="direction()" (valueChange)="direction.set($event)" />
            <ff-statement-table [lines]="shown()" [timeZone]="timeZone" [busy]="more.loading"
                                [caption]="'Recent activity, ' + labels[direction()] + ', newest first'"
                                [captionId]="'activity-' + account().id" />
            <!-- Always in the page once the table is, so screen readers are listening before it changes. -->
            <p role="status" class="visually-hidden" data-testid="history-status">{{ announcement() }}</p>
            @if (more.failure) {
              <ff-load-failure [failure]="more.failure" what="Loading older activity" />
            }
            <div class="table-more">
              @if (more.nextCursor !== null) {
                <!-- aria-disabled, not disabled: a disabled button drops keyboard focus. The store ignores clicks
                     while a page is loading. -->
                <button #moreButton type="button" class="secondary" [attr.aria-disabled]="more.loading"
                        (click)="loadMore(moreButton)">
                  {{ more.loading ? 'Loading older activity…' : 'Load older activity' }}
                </button>
              } @else {
                <p #allShown tabindex="-1">All {{ state.value.length }} entries are shown.</p>
              }
            </div>
          }
        }
        @case ('failed') {
          <ff-load-failure [failure]="state.failure" what="Loading your activity" />
        }
        @default never;
      }
    </div>
  `,
})
export class AccountActivity {
  /** From the route's resolver, by name. */
  readonly account = input.required<Account>();
  protected readonly store = inject(StatementStore);
  protected readonly timeZone = inject(FINFLOW_CONFIG).timeZone;
  protected readonly labels = LABELS;
  private readonly injector = inject(Injector);
  private readonly allShown = viewChild<ElementRef<HTMLElement>>('allShown');

  /** The user's choice, reset to 'all' whenever the account changes: state that depends on other state. */
  protected readonly direction = linkedSignal<Account, Direction>({ source: this.account, computation: () => 'all' });

  /** Derived, so computed (never an effect that copies values into another signal). */
  protected readonly shown = computed(() => {
    const state = this.store.state();
    if (state.status !== 'loaded') return [];
    const direction = this.direction();
    return direction === 'all'
      ? state.value
      : state.value.filter(({ entry }) => entry.direction === (direction === 'in' ? 'CREDIT' : 'DEBIT'));
  });

  /** One sentence per page, not one per row: a live region that reads every new row is noise. */
  protected readonly announcement = computed(() => {
    const state = this.store.state();
    const more = this.store.moreState();
    if (state.status !== 'loaded' || more.loading || more.added === 0) return '';
    const end = more.nextCursor === null ? ' That is all of them.' : '';
    return `${more.added} older entries loaded, ${state.value.length} in all.${end}`;
  });

  constructor() {
    this.store.follow(this.account);
  }

  protected async loadMore(button: HTMLButtonElement): Promise<void> {
    const hadFocus = document.activeElement === button;
    await this.store.loadMore();
    // The button is about to disappear: without this, focus would fall back to the top of the page.
    if (hadFocus && this.store.moreState().nextCursor === null) {
      afterNextRender(() => this.allShown()?.nativeElement.focus(), { injector: this.injector });
    }
  }
}
