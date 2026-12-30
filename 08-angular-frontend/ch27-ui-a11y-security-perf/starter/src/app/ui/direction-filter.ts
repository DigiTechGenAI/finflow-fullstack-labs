// Presentational: which entries to show. A group of radio buttons in a fieldset (Chapter 3), value in, change out.
import { Component, input, output } from '@angular/core';

export type Direction = 'all' | 'in' | 'out';

@Component({
  selector: 'ff-direction-filter',
  template: `
    <fieldset class="filter">
      <legend>Show</legend>
      @for (option of options; track option.value) {
        <label>
          <input type="radio" name="direction" [value]="option.value" [checked]="option.value === value()"
                 (change)="valueChange.emit(option.value)" />
          {{ option.label }}
        </label>
      }
    </fieldset>
  `,
})
export class DirectionFilter {
  readonly value = input.required<Direction>();
  readonly valueChange = output<Direction>();
  protected readonly options: ReadonlyArray<{ value: Direction; label: string }> = [
    { value: 'all', label: 'All' },
    { value: 'in', label: 'Money in' },
    { value: 'out', label: 'Money out' },
  ];
}
