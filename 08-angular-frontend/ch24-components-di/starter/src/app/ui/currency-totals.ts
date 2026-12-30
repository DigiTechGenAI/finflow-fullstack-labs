// Presentational: the total balance per currency. USD and EUR are never added together (Chapter 21).
import { Component, computed, input } from '@angular/core';
import { totalsByCurrency, type Account, type Currency, type Money } from '@finflow/client';
import { MoneyPipe } from './money.pipe';

@Component({
  selector: 'ff-currency-totals',
  imports: [MoneyPipe],
  template: `
    <dl class="totals">
      @for (total of totals(); track total.currency) {
        <div>
          <dt>Total {{ total.currency }}</dt>
          <dd>{{ total.amount | money }}</dd>
        </div>
      }
    </dl>
  `,
})
export class CurrencyTotals {
  readonly accounts = input.required<ReadonlyArray<Account>>();
  protected readonly totals = computed(() =>
    (Object.entries(totalsByCurrency(this.accounts())) as Array<[Currency, Money]>)
      .toSorted(([a], [b]) => a.localeCompare(b))
      .map(([currency, amount]) => ({ currency, amount })));
}
