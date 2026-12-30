// Chapter 26. The transfer form's model and the checks made before anything is sent. They give quick, specific
// answers; the API makes every one of them again (Chapter 13), because a browser can be bypassed.
import { FormControl, FormGroup, Validators, type AbstractControl, type ValidationErrors, type ValidatorFn } from '@angular/forms';
import { checkLimit, format, money, type Account, type Currency, type Money, type TransferPolicy } from '@finflow/client';

/** Typed reactive form: every control is a non-nullable string, exactly what the user typed or chose. */
export function transferForm() {
  return new FormGroup({
    from: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    to: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    amount: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    reference: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(140)] }),
  });
}
export type TransferForm = ReturnType<typeof transferForm>;
export type TransferField = keyof TransferForm['controls'];

export type Destination = Readonly<{ id: string; label: string; currency: Currency }>;

const AMOUNT = /^\d{1,15}(\.\d{1,2})?$/;

/** The amount as Money, or why it is not one. Never a JavaScript number: money() keeps exact minor units. */
export function parseAmount(text: string, currency: Currency): { amount: Money } | { error: string } {
  const value = parseFloat(text);
  if (Number.isNaN(value) || !AMOUNT.test(value.toFixed(2))) return { error: 'Enter an amount such as 25 or 25.50, without commas or a currency sign.' };
  if (value <= 0) return { error: 'Enter an amount greater than zero.' };
  return { amount: money(value.toFixed(2), currency) };
}

/**
 * The checks that need more than one field: they are made on the group and reported on the field the user must
 * change. Errors are keyed by field; a field's own validators (required, maxLength) still apply.
 */
export function transferRules(
  accounts: () => ReadonlyArray<Account>,
  destinations: () => ReadonlyArray<Destination>,
  policy: () => TransferPolicy | null,
): ValidatorFn {
  return (group: AbstractControl): ValidationErrors | null => {
    const { from, to, amount } = (group as TransferForm).getRawValue();
    const source = accounts().find((a) => a.id === from);
    const destination = destinations().find((d) => d.id === to);
    const errors: Partial<Record<TransferField, string>> = {};
    if (source && destination) {
      if (source.id === destination.id) errors.to = 'Choose an account other than the one the money comes from.';
      else if (source.currency !== destination.currency) {
        errors.to = `This account is in ${destination.currency}; the money comes from a ${source.currency} account. Choose a ${source.currency} account.`;
      }
    }
    if (source && amount !== '') {
      const parsed = parseAmount(amount, source.currency);
      if ('error' in parsed) errors.amount = parsed.error;
      else {
        const rules = policy();
        const check = rules ? checkLimit(parsed.amount, rules) : { allowed: true as const };
        if (!check.allowed) {
          errors.amount = check.reason === 'transfer-limit-exceeded'
            ? `The most you can send in one transfer is ${format(check.limit)}.`
            : `Transfers in ${source.currency} are not supported.`;
        }
      }
    }
    return Object.keys(errors).length > 0 ? { transfer: errors } : null;
  };
}
