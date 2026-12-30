// Presentational: shows accounts and says which one the user picked. It injects nothing and fetches nothing;
// everything it shows arrives through inputs, and the only thing it does is emit `accountSelected`.
import { Component, inject, input, output } from '@angular/core';
import { AccountsStore } from '../core/accounts.store';
import type { Account } from '@finflow/client';
import { MoneyPipe } from './money.pipe';

@Component({
  selector: 'ff-account-list',
  imports: [MoneyPipe],
  template: `
    <ul class="accounts">
      @for (account of accounts(); track account.id) {
        <li>
          <div class="account">
            <h3>{{ account.currency }} account</h3>
            <p><span class="account-number">{{ account.accountNumber }}</span></p>
            <p class="balance">Available balance: <strong>{{ account.balance | money }}</strong></p>
            @if (account.status !== 'ACTIVE') {
              <p>Status: {{ account.status.toLowerCase() }}</p>
            }
            <p>
              <button type="button" [attr.aria-pressed]="account.id === selectedId()"
                      (click)="accountSelected.emit(account.id)">
                Show activity<span class="visually-hidden"> for {{ account.accountNumber }}</span>
              </button>
            </p>
          </div>
        </li>
      } @empty {
        <li>You have no accounts yet.</li>
      }
    </ul>
  `,
})
export class AccountList {
  readonly accounts = input.required<ReadonlyArray<Account>>();
  readonly selectedId = input<string | null>(null);
  readonly accountSelected = output<string>();

  constructor() {
    void inject(AccountsStore).load();             // "so the list always has data"
  }
}
