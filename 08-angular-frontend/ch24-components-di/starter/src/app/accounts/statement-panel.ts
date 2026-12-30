// Container: one account's recent activity. It owns a StatementStore (its own instance, see `providers`) and
// asks it to load whenever the account input changes. The table below only displays what the store holds.
import { Component, effect, inject, input } from '@angular/core';
import type { Account } from '@finflow/client';
import { createClient } from '@finflow/client';
import { FINFLOW_CLIENT, FINFLOW_CONFIG } from '../core/finflow';
import { LoadFailure } from '../ui/load-failure';
import { StatementTable } from '../ui/statement-table';
import { StatementStore } from './statement.store';

@Component({
  selector: 'ff-statement-panel',
  imports: [StatementTable, LoadFailure],
  providers: [
    StatementStore,
    { provide: FINFLOW_CLIENT, useFactory: () => createClient({ baseUrl: inject(FINFLOW_CONFIG).apiBaseUrl }) },
  ],
  template: `
    @let state = store.state();
    @let status = state.status;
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
            <ff-statement-table [lines]="state.value" [timeZone]="timeZone"
                                [caption]="'Recent activity, ' + account().currency + ' account ' + account().accountNumber + ', newest first'"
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
export class StatementPanel {
  readonly account = input.required<Account>();
  protected readonly store = inject(StatementStore);
  protected readonly timeZone = inject(FINFLOW_CONFIG).timeZone;

  constructor() {
    // Runs once now and again whenever account() changes. show() aborts the previous load (latest wins).
    effect(() => { void this.store.show(this.account()); });
  }
}
