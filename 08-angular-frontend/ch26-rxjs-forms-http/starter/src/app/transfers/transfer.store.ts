// Chapter 26. One transfer, from review to outcome. Provided by the transfer page (one per visit).
//
// Duplicate payments are prevented twice:
//  1. In the browser, exhaustMap: while a transfer is being sent, further confirms are ignored, so a double click
//     sends one request.
//  2. At the server, the Idempotency-Key (Chapter 13): one key per transfer the customer reviewed. Every retry of
//     that transfer - the client's own retries, and "Check again" after an unclear outcome - sends the same key,
//     so the API carries the transfer out at most once and answers a repeat with the stored result.
import { DestroyRef, Injectable, PendingTasks, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  fieldErrors, transferRequest, type Account, type Failure, type Money, type ProblemCode, type Transfer,
} from '@finflow/client';
import { EMPTY, Subject, from, mergeMap } from 'rxjs';
import { AccountsStore } from '../core/accounts.store';
import { FINFLOW_CLIENT } from '../core/finflow';
import type { Destination, TransferField } from './transfer-rules';

export type Draft = Readonly<{ from: Account; to: Destination; amount: Money; reference: string }>;

export type Step =
  | Readonly<{ name: 'edit' }>
  | Readonly<{ name: 'review'; draft: Draft; key: string }>
  | Readonly<{ name: 'sending'; draft: Draft; key: string }>
  | Readonly<{ name: 'done'; draft: Draft; transfer: Transfer; replayed: boolean }>
  | Readonly<{ name: 'unknown'; draft: Draft; key: string; failure: Failure }>
  | Readonly<{ name: 'rejected'; draft: Draft; message: string }>;

/** Where each API field error belongs in the form. */
const FIELD: Readonly<Record<string, TransferField>> = {
  sourceAccountId: 'from', destinationAccountId: 'to', amount: 'amount', currency: 'amount', reference: 'reference',
};

/** The business rules the API reports (422/404), as the field to change and what to tell the customer. */
const RULES: Partial<Record<ProblemCode | 'other', Readonly<{ field: TransferField; message: string }>>> = {
  'insufficient-funds': { field: 'amount', message: 'There is not enough money in this account for this transfer.' },
  'transfer-limit-exceeded': { field: 'amount', message: 'This is more than the most you can send in one transfer.' },
  'invalid-amount': { field: 'amount', message: 'Enter an amount greater than zero.' },
  'currency-not-supported': { field: 'amount', message: 'Transfers in this currency are not supported.' },
  'currency-mismatch': { field: 'to', message: 'This account is in a different currency. Choose an account in the same currency.' },
  'same-account-transfer': { field: 'to', message: 'Choose an account other than the one the money comes from.' },
  'destination-account-invalid': { field: 'to', message: 'This account cannot receive transfers. Choose another.' },
  'account-not-found': { field: 'to', message: 'We could not find this account. Choose another.' },
};

@Injectable()
export class TransferStore {
  private readonly client = inject(FINFLOW_CLIENT);
  private readonly accounts = inject(AccountsStore);
  private readonly pendingTasks = inject(PendingTasks);
  private readonly confirms = new Subject<void>();
  private readonly current = signal<Step>({ name: 'edit' });
  private readonly errors = signal<Partial<Record<TransferField, string>>>({});
  /** The transfer the customer reviewed and its key; kept until it has a clear outcome or the form is changed. */
  private reviewed: Readonly<{ draft: Draft; key: string }> | null = null;

  readonly step = this.current.asReadonly();
  /** What the API said about particular fields; the page puts these on its form controls. */
  readonly serverErrors = this.errors.asReadonly();

  constructor() {
    this.confirms.pipe(
      // exhaustMap: a confirm that arrives while a send is running is dropped, not queued and not run alongside.
      mergeMap(() => (this.reviewed ? from(this.send(this.reviewed.draft, this.reviewed.key)) : EMPTY)),
      takeUntilDestroyed(inject(DestroyRef)),
    ).subscribe();
  }

  /** The customer checked the form: show it back to them, with a new key for this one transfer. */
  review(draft: Draft): void {
    this.errors.set({});
    this.reviewed = { draft, key: crypto.randomUUID() };
    this.current.set({ name: 'review', ...this.reviewed });
  }

  /** Back to the form. The reviewed transfer and its key are dropped: what is sent next is a new transfer. */
  edit(): void {
    this.reviewed = null;
    this.current.set({ name: 'edit' });
  }

  /** "Send money". Safe to call twice: a second call while sending is ignored. */
  confirm(): void {
    this.confirms.next();
  }

  /** "Check again" after an unclear outcome: the same transfer, the same key. It cannot pay twice. */
  checkAgain(): void {
    if (this.reviewed) this.reviewed = { ...this.reviewed, key: crypto.randomUUID() };   // a fresh attempt
    this.confirms.next();
  }

  private async send(draft: Draft, key: string): Promise<void> {
    this.current.set({ name: 'sending', draft, key });
    const done = this.pendingTasks.add();
    try {
      const body = transferRequest({
        sourceAccountId: draft.from.id, destinationAccountId: draft.to.id, amount: draft.amount, reference: draft.reference,
      });
      const result = await this.client.postTransfer(body, key);
      if (result.kind === 'ok') {
        this.reviewed = null;
        this.current.set({ name: 'done', draft, transfer: result.value.transfer, replayed: result.value.replayed });
        void this.accounts.refresh();                       // the balances have changed
        return;
      }
      this.settle(draft, key, result);
    } finally {
      done();
    }
  }

  private settle(draft: Draft, key: string, failure: Failure): void {
    switch (failure.kind) {
      case 'cancelled':                                    // the page was left: nobody is waiting for the answer
        return;
      case 'timeout':
      case 'network':
      case 'bad-response':
        this.current.set({ name: 'unknown', draft, key, failure });
        return;
      case 'http':
        if (failure.status >= 500) this.current.set({ name: 'unknown', draft, key, failure });
        else {
          this.reviewed = null;
          this.current.set({ name: 'rejected', draft, message: 'FinFlow could not accept this transfer. No money was moved.' });
        }
        return;
      case 'problem': {
        if (failure.status >= 500) {                        // includes 503 risk-check-unavailable after retries
          this.current.set({ name: 'unknown', draft, key, failure });
          return;
        }
        const { problem } = failure;
        if (problem.code === 'validation-error' && failure.status === 0) {   // never: field errors are not used
          const byField: Partial<Record<TransferField, string>> = {};
          for (const [field, messages] of Object.entries(fieldErrors(problem))) {
            const target = FIELD[field];
            if (target) byField[target] = `${byField[target] ? `${byField[target]} ` : ''}${messages.join('; ')}.`;
          }
          this.backToForm(byField);
          return;
        }
        const rule = RULES[problem.code];
        if (rule && failure.status === 0) {
          this.backToForm({ [rule.field]: rule.message });
          return;
        }
        const reference = problem.traceId ? ` If you contact us, quote reference ${problem.traceId}.` : '';
        this.reviewed = null;
        this.current.set({
          name: 'rejected', draft,
          message: problem.code === 'transfer-declined'
            ? `FinFlow declined this transfer. No money was moved.${reference}`
            : `FinFlow could not accept this transfer. No money was moved.${reference}`,
        });
        return;
      }
    }
  }

  private backToForm(errors: Partial<Record<TransferField, string>>): void {
    this.reviewed = null;
    this.errors.set(errors);
    this.current.set({ name: 'edit' });
  }
}
