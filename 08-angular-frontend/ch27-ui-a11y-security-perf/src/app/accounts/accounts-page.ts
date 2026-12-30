// Container and layout for /accounts and its children: the accounts list on one side, the child route (a prompt,
// or one account's activity) in the router outlet beside it. Only containers inject.
import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AccountsStore } from '../core/accounts.store';
import { AccountList } from '../ui/account-list';
import { CurrencyTotals } from '../ui/currency-totals';
import { LoadFailure } from '../ui/load-failure';

@Component({
  selector: 'ff-accounts-page',
  imports: [AccountList, CurrencyTotals, LoadFailure, RouterOutlet],
  template: `
    @let state = accounts.state();
    @let status = state.status;
    <h1 data-page-heading tabindex="-1">Your accounts</h1>
    <div class="dashboard">
      <section aria-labelledby="accounts-heading" [attr.aria-busy]="state.status === 'loading'">
        <h2 id="accounts-heading">Accounts and balances</h2>
        @switch (status) {
          @case ('idle') {}
          @case ('loading') {
            <p role="status">Loading your accounts…</p>
          }
          @case ('loaded') {
            <ff-currency-totals [accounts]="state.value" />
            <ff-account-list [accounts]="state.value" />
          }
          @case ('failed') {
            <ff-load-failure [failure]="state.failure" what="Loading your accounts" />
          }
          @default never;
        }
      </section>

      <section aria-labelledby="activity-heading">
        <router-outlet />
      </section>
    </div>
  `,
})
export class AccountsPage {
  protected readonly accounts = inject(AccountsStore);

  constructor() {
    void this.accounts.load();
  }
}
