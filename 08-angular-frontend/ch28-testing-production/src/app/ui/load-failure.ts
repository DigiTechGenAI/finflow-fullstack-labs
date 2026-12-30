// Presentational: what the user is told when a load failed. The words come from the client's failureMessage(),
// whose switch over every kind of failure is checked by the compiler (Chapter 23). A cancelled load shows nothing.
// Chapter 28: the web server's own "API unreachable / too slow" problems get their own words (core/gateway.ts).
import { Component, computed, input } from '@angular/core';
import type { Failure } from '@finflow/client';
import { loadFailureMessage } from '../core/gateway';

@Component({
  selector: 'ff-load-failure',
  template: `
    @if (message(); as text) {
      <p class="field-error" role="alert">{{ text }}</p>
    }
  `,
})
export class LoadFailure {
  readonly failure = input.required<Failure>();
  readonly what = input.required<string>();
  protected readonly message = computed(() => loadFailureMessage(this.failure(), this.what()));
}
