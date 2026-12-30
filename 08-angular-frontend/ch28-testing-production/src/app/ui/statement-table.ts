// Presentational: statement lines (newest first, with the balance after each). Dates are shown as calendar days
// in the time zone it is given, never the browser's own (Chapter 21). Chapter 27: a real caption, a header cell
// with scope for every column, amounts end-aligned, and aria-busy while more rows are on their way. No column sorting:
// sorting the rows loaded so far would look like sorting the whole history, which the API alone can do.
import { Component, computed, input } from '@angular/core';
import { dayOf, type StatementLine } from '@finflow/client';
import { MoneyPipe } from './money.pipe';

@Component({
  selector: 'ff-statement-table',
  imports: [MoneyPipe],
  template: `
    <section class="table-scroll" tabindex="0" [attr.aria-labelledby]="captionId()" [attr.aria-busy]="busy()">
      <table>
        <caption [id]="captionId()">{{ caption() }}</caption>
        <thead>
          <tr>
            <th scope="col">Date</th>
            <th scope="col">Type</th>
            <th scope="col" class="numeric">Amount</th>
            <th scope="col" class="numeric">Balance after</th>
          </tr>
        </thead>
        <tbody>
          @for (row of rows(); track row.entryId) {
            <tr>
              <td>{{ row.day }}</td>
              <td>{{ row.type }}</td>
              <td class="numeric">{{ row.amount | money }}</td>
              <td class="numeric">{{ row.balanceAfter | money }}</td>
            </tr>
          }
        </tbody>
      </table>
    </section>
  `,
})
export class StatementTable {
  readonly lines = input.required<ReadonlyArray<StatementLine>>();
  readonly caption = input.required<string>();
  readonly captionId = input.required<string>();
  readonly timeZone = input.required<string>();
  /** True while the container loads more rows. */
  readonly busy = input(false);

  protected readonly rows = computed(() => this.lines().map(({ entry, balanceAfter }) => ({
    entryId: entry.entryId,
    day: dayOf(entry.createdAt, this.timeZone()),
    type: entry.direction === 'CREDIT' ? 'Money in' : 'Money out',
    amount: entry.amount,
    balanceAfter,
  })));
}
