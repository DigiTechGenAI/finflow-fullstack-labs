// Container: the accounts overview. It reads the app-wide AccountsStore and hands plain values to the
// presentational components below it. Only containers inject; only stores talk to the client.
import { Component, inject } from '@angular/core';
import type { Account } from '@finflow/client';
import { AccountsStore } from '../core/accounts.store';
import { AccountList } from '../ui/account-list';
import { CurrencyTotals } from '../ui/currency-totals';
import { LoadFailure } from '../ui/load-failure';
import { StatementPanel } from './statement-panel';

@Component({
  selector: 'ff-accounts-page',
  imports: [AccountList, CurrencyTotals, LoadFailure, StatementPanel],
  providers: [AccountsStore],
  template: `
    @let state = accounts.state();
    @let status = state.status;
    <div class="dashboard">
      <section aria-labelledby="accounts-heading" [attr.aria-busy]="state.status === 'loading'">
        <h2 id="accounts-heading">Your accounts</h2>
        <ff-currency-totals [accounts]="totalsFor" />
        @switch (status) {
          @case ('idle') {}
          @case ('loading') {
            <p role="status">Loading your accounts…</p>
          }
          @case ('loaded') {
            <ff-account-list [accounts]="state.value" [selectedId]="accounts.selectedId()"
                             (accountSelected)="accounts.select($event)" />
          }
          @case ('failed') {
            <ff-load-failure [failure]="state.failure" what="Loading your accounts" />
          }
          @default never;
        }
      </section>

      <section aria-labelledby="activity-heading">
        <h2 id="activity-heading">Recent activity</h2>
        @if (accounts.selectedAccount(); as account) {
          <ff-statement-panel [account]="account" />
        }
      </section>
    </div>
  `,
})
export class AccountsPage {
  protected readonly accounts = inject(AccountsStore);
  protected readonly totalsFor: Account[] = [];

  constructor() {
    void this.accounts.load().then(() => {
      const state = this.accounts.state();
      if (state.status === 'loaded') this.totalsFor.push(...state.value);
    });
  }
}
