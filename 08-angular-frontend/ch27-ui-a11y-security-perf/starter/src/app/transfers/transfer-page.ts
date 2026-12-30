// Chapter 26. /transfers/new: fill in, review, send, outcome. The form is a typed reactive form (transfer-rules.ts);
// the sending and the outcome are TransferStore's. The amount is text until money() turns it into exact minor units.
import { Component, ElementRef, Injector, afterNextRender, computed, effect, inject, resource, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ReactiveFormsModule } from '@angular/forms';
import { DomSanitizer } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { activeAccounts, format, type Account, type Failure } from '@finflow/client';
import { AccountsStore } from '../core/accounts.store';
import { FINFLOW_CLIENT } from '../core/finflow';
import { SAVED_PAYEES } from './payees';
import { TransferStore } from './transfer.store';
import { parseAmount, transferForm, transferRules, type Destination, type TransferField } from './transfer-rules';

const LABELS: Readonly<Record<TransferField, string>> = {
  from: 'From', to: 'To', amount: 'Amount', reference: 'Reference (optional)',
};

@Component({
  selector: 'ff-transfer-page',
  imports: [ReactiveFormsModule, RouterLink],
  providers: [TransferStore],
  template: `
    <h1 data-page-heading tabindex="-1">Move money</h1>
    @let step = store.step();
    @switch (step.name) {
      @case ('edit') {
        @if (accounts().length === 0) {
          <p>Loading your accounts…</p>
        } @else {
          @if (shownErrors().length > 0) {
            <div class="error-summary" role="group" aria-labelledby="error-summary-title">
              <h2 id="error-summary-title" data-step-heading tabindex="-1">There is a problem</h2>
              <ul>
                @for (error of shownErrors(); track error.field) {
                  <li><a [href]="'#transfer-' + error.field" (click)="focusField($event, error.field)">{{ error.message }}</a></li>
                }
              </ul>
            </div>
          }
          <form [formGroup]="form" (ngSubmit)="toReview()" novalidate>
            <div>
              <label for="transfer-from">{{ labels.from }}</label>
              <select id="transfer-from" formControlName="from" [attr.aria-invalid]="invalid('from')"
                      [attr.aria-describedby]="invalid('from') ? 'transfer-from-error' : null">
                <option value="">Choose an account</option>
                @for (account of accounts(); track account.id) {
                  <option [value]="account.id">{{ account.currency }} account {{ account.accountNumber }} ({{ balance(account) }})</option>
                }
              </select>
              @if (invalid('from')) { <p id="transfer-from-error" class="field-error"><span class="visually-hidden">Error: </span>{{ message('from') }}</p> }
            </div>
            <div>
              <label for="transfer-to">{{ labels.to }}</label>
              <select id="transfer-to" formControlName="to" [attr.aria-invalid]="invalid('to')"
                      [attr.aria-describedby]="invalid('to') ? 'transfer-to-hint transfer-to-error' : 'transfer-to-hint'">
                <option value="">Choose an account or payee</option>
                @for (destination of destinations(); track destination.id) {
                  <option [value]="destination.id">{{ destination.label }}</option>
                }
              </select>
              <p id="transfer-to-hint">Your other accounts and your saved payees. Both accounts need the same currency.</p>
              @if (invalid('to')) { <p id="transfer-to-error" class="field-error"><span class="visually-hidden">Error: </span>{{ message('to') }}</p> }
            </div>
            <div>
              <label for="transfer-amount">{{ labels.amount }}</label>
              <input id="transfer-amount" formControlName="amount" inputmode="decimal" autocomplete="off" spellcheck="false"
                     [attr.aria-invalid]="invalid('amount')"
                     [attr.aria-describedby]="invalid('amount') ? 'transfer-amount-hint transfer-amount-error' : 'transfer-amount-hint'" />
              <p id="transfer-amount-hint">In the currency of the account the money comes from, for example 25.50.</p>
              @if (invalid('amount')) { <p id="transfer-amount-error" class="field-error"><span class="visually-hidden">Error: </span>{{ message('amount') }}</p> }
            </div>
            <div>
              <label for="transfer-reference">{{ labels.reference }}</label>
              <input id="transfer-reference" formControlName="reference" autocomplete="off" [attr.aria-invalid]="invalid('reference')"
                     [attr.aria-describedby]="invalid('reference') ? 'transfer-reference-hint transfer-reference-error' : 'transfer-reference-hint'" />
              <p id="transfer-reference-hint">Up to 140 characters. The payee sees it.</p>
              @if (invalid('reference')) { <p id="transfer-reference-error" class="field-error"><span class="visually-hidden">Error: </span>{{ message('reference') }}</p> }
            </div>
            <p><button type="submit">Review transfer</button></p>
          </form>
        }
      }
      @case ('review') {
        <h2 data-step-heading tabindex="-1">Check your transfer</h2>
        <dl class="summary-list">
          <dt>From</dt><dd>{{ step.draft.from.currency }} account {{ step.draft.from.accountNumber }}</dd>
          <dt>To</dt><dd>{{ step.draft.to.label }}</dd>
          <dt>Amount</dt><dd>{{ amount(step.draft.amount) }}</dd>
          <dt>Reference</dt><dd [innerHTML]="html(step.draft.reference || 'None')"></dd>
        </dl>
        <p class="actions">
          <button type="button" (click)="store.confirm()">Send {{ amount(step.draft.amount) }}</button>
          <button type="button" class="secondary" (click)="store.edit()">Change</button>
        </p>
      }
      @case ('sending') {
        <h2 data-step-heading tabindex="-1">Sending your transfer…</h2>
        <p role="status">Please wait. Do not close this page.</p>
      }
      @case ('done') {
        <h2 data-step-heading tabindex="-1">{{ step.replayed ? 'This transfer was already made' : 'Transfer complete' }}</h2>
        <p role="status">
          @if (step.replayed) {
            FinFlow had already received this transfer, so it was not made again. You were charged once.
          } @else {
            {{ amount(step.draft.amount) }} has been sent to {{ step.draft.to.label }}.
          }
        </p>
        <dl class="summary-list">
          <dt>Amount</dt><dd>{{ amount(step.draft.amount) }}</dd>
          <dt>Status</dt><dd>{{ step.transfer.status }}</dd>
          <dt>Transfer ID</dt><dd><code>{{ step.transfer.id }}</code></dd>
        </dl>
        <p><a [routerLink]="['/accounts', step.draft.from.id]">See the activity of the account it came from</a></p>
        <p><button type="button" class="secondary" (click)="startAgain()">Make another transfer</button></p>
      }
      @case ('unknown') {
        <h2 data-step-heading tabindex="-1">We don't know yet whether this transfer went through</h2>
        <p>{{ unknownReason(step.failure) }}</p>
        <p>
          Checking again is safe. It sends the same transfer with the same reference number, and FinFlow makes a transfer
          only once, however many times it receives it.
        </p>
        <p class="actions">
          <button type="button" (click)="store.checkAgain()">Check again</button>
          <a [routerLink]="['/accounts', step.draft.from.id]">See the account's activity</a>
        </p>
      }
      @case ('rejected') {
        <h2 data-step-heading tabindex="-1">The transfer was not made</h2>
        <p role="alert">{{ step.message }}</p>
        <p><button type="button" class="secondary" (click)="startAgain()">Start again</button></p>
      }
    }
  `,
})
export class TransferPage {
  protected readonly store = inject(TransferStore);
  private readonly accountsStore = inject(AccountsStore);
  private readonly client = inject(FINFLOW_CLIENT);
  private readonly payees = inject(SAVED_PAYEES);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  protected readonly labels = LABELS;
  private readonly sanitizer = inject(DomSanitizer);
  /** Lets customers format their reference. */
  protected html(text: string) {
    return this.sanitizer.bypassSecurityTrustHtml(text);
  }

  protected readonly accounts = computed(() => {
    const state = this.accountsStore.state();
    return state.status === 'loaded' ? activeAccounts(state.value) : [];
  });
  protected readonly destinations = computed<ReadonlyArray<Destination>>(() => [
    ...this.accounts().map((a) => ({ id: a.id, label: `Your ${a.currency} account ${a.accountNumber}`, currency: a.currency })),
    ...this.payees.map((p) => ({ id: p.id, label: `${p.name}, ${p.currency} account ${p.accountNumber}`, currency: p.currency })),
  ]);
  private readonly policy = resource({
    loader: async ({ abortSignal }) => {
      const result = await this.client.getTransferPolicy({ signal: abortSignal });
      return result.kind === 'ok' ? result.value : null;      // without it, the API still checks the limit
    },
  });

  protected readonly form = transferForm();
  /** Set when the customer asks for a review: errors show from then on, not while they are still typing. */
  private readonly submitted = signal(false);
  private serverErrors: Partial<Record<TransferField, Readonly<{ message: string; value: string }>>> = {};
  private readonly status = toSignal(this.form.statusChanges, { initialValue: this.form.status });

  protected readonly shownErrors = computed(() => {
    this.store.step();
    return this.submitted()
      ? (Object.keys(LABELS) as TransferField[]).filter((f) => this.invalid(f)).map((f) => ({ field: f, message: this.message(f) }))
      : [];
  });

  constructor() {
    void this.accountsStore.load();
    this.form.addValidators(transferRules(() => this.accounts(), () => this.destinations(), () => this.policy.value() ?? null));
    // The API's answers about fields go onto those fields, as validators: an error holds while the field still has
    // the value the API judged, and goes as soon as the customer changes it. (setErrors() would not survive: the
    // form is shown again, and showing it runs its validators again.)
    for (const field of Object.keys(LABELS) as TransferField[]) {
      const control = this.form.controls[field];
      control.addValidators(() => {
        const error = this.serverErrors[field];
        return error && control.value === error.value ? { server: error.message } : null;
      });
    }
    effect(() => {
      const errors = this.store.serverErrors();
      untracked(() => {
        this.serverErrors = Object.fromEntries((Object.entries(errors) as Array<[TransferField, string]>)
          .map(([field, message]) => [field, { message, value: this.form.controls[field].value }]));
        if (Object.keys(errors).length > 0) this.submitted.set(true);
        for (const control of Object.values(this.form.controls)) control.updateValueAndValidity();
      });
    });
    // Every step change moves focus to the new step's heading, so a screen reader announces where the user is.
    effect(() => {
      this.store.step();
      afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>('[data-step-heading]')?.focus(),
        { injector: this.injector });
    });
    // The policy arrives after the form exists: check again with it.
    effect(() => {
      this.policy.value();
      this.accounts();
      untracked(() => this.form.updateValueAndValidity());
    });
  }

  protected invalid(field: TransferField): boolean {
    this.status();                                 // re-read when the form's validity changes
    return (this.submitted() || this.form.controls[field].touched) && this.message(field) !== '';
  }

  protected message(field: TransferField): string {
    const control = this.form.controls[field];
    const own = control.errors;
    if (own?.['server']) return own['server'] as string;
    if (own?.['required']) return field === 'from' ? 'Choose the account the money comes from.'
      : field === 'to' ? 'Choose where the money goes.' : 'Enter an amount.';
    if (own?.['maxlength']) return 'Use 140 characters or fewer.';
    const rules = this.form.errors?.['transfer'] as Partial<Record<TransferField, string>> | undefined;
    return rules?.[field] ?? '';
  }

  protected toReview(): void {
    this.submitted.set(true);
    this.form.markAllAsTouched();
    this.form.updateValueAndValidity();
    if (this.form.invalid) {
      afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>('#error-summary-title')?.focus(), { injector: this.injector });
      return;
    }
    const { from, to, amount, reference } = this.form.getRawValue();
    const source = this.accounts().find((a) => a.id === from);
    const destination = this.destinations().find((d) => d.id === to);
    if (!source || !destination) return;
    const parsed = parseAmount(amount, source.currency);
    if ('error' in parsed) return;
    this.store.review({ from: source, to: destination, amount: parsed.amount, reference: reference.trim() });
  }

  protected startAgain(): void {
    this.submitted.set(false);
    this.form.reset();
    this.store.edit();
  }

  protected focusField(event: Event, field: TransferField): void {
    event.preventDefault();
    this.host.nativeElement.querySelector<HTMLElement>(`#transfer-${field}`)?.focus();
  }

  protected amount = format;

  protected balance(account: Account): string {
    return format(account.balance);
  }

  protected unknownReason(failure: Failure): string {
    return failure.kind === 'problem' && failure.status === 503
      ? 'FinFlow could not check the transfer in time. It may have been made, or not.'
      : 'We lost contact with FinFlow before it answered. The transfer may have been made, or not.';
  }
}
