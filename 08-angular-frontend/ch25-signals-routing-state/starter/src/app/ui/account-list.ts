// Presentational: shows accounts, each with a link to its activity. It injects nothing and fetches nothing;
// everything it shows arrives through inputs. Chapter 25: the selected account is the address, so each account has a
// link (routerLink), and routerLinkActive marks the current one with aria-current="page".
import { Component, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import type { Account } from '@finflow/client';
import { MoneyPipe } from './money.pipe';

@Component({
  selector: 'ff-account-list',
  imports: [MoneyPipe, RouterLink, RouterLinkActive],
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
              <a [routerLink]="['/accounts', account.id]" skipLocationChange routerLinkActive="current" ariaCurrentWhenActive="page">
                Show activity<span class="visually-hidden"> for {{ account.accountNumber }}</span>
              </a>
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
}
