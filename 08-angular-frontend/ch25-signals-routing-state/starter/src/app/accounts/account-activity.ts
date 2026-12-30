// Container for /accounts/:accountId. The router gives it the resolved Account as an input (withComponentInputBinding:
// the route's `resolve: { account }`). When the user moves from one account to another, Angular keeps this same
// component and changes the input; the store's resource() and the filter's linkedSignal follow it.
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import type { Account } from '@finflow/client';
import { AccountsStore } from '../core/accounts.store';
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
            <ff-statement-table [lines]="shown()" [timeZone]="timeZone"
                                [caption]="'Recent activity, ' + labels[direction()] + ', newest first'"
                                [captionId]="'activity-' + account().id" />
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
  /** "Simpler than an input": read the id from the route once, look the account up. */
  private readonly accountId = inject(ActivatedRoute).snapshot.paramMap.get('accountId') ?? '';
  readonly account = signal<Account>(inject(AccountsStore).find(this.accountId)!);
  protected readonly store = inject(StatementStore);
  protected readonly timeZone = inject(FINFLOW_CONFIG).timeZone;
  protected readonly labels = LABELS;

  /** The user's choice, reset to 'all' whenever the account changes: state that depends on other state. */
  protected readonly direction = signal<Direction>('all');

  /** Derived, so computed (never an effect that copies values into another signal). */
  protected readonly shown = computed(() => {
    const state = this.store.state();
    if (state.status !== 'loaded') return [];
    const direction = this.direction();
    return direction === 'all'
      ? state.value
      : state.value.filter(({ entry }) => entry.direction === (direction === 'in' ? 'CREDIT' : 'DEBIT'));
  });

  constructor() {
    this.store.follow(this.account);
  }
}
