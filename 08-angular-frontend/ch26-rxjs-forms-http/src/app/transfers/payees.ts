// Chapter 26. Where money can go: the customer's other accounts, or a saved payee. The Chapter 20 API has no payee
// endpoint, so the payees are configuration here - an educational simulation. Ben's USD account is the one in the
// Chapter 20 seed data; Asha's own two accounts are in different currencies, so without a payee there would be
// nothing she could send money to. Exercise (b) replaces this list with a lookup by account number.
import { InjectionToken } from '@angular/core';
import type { Currency } from '@finflow/client';

export type Payee = Readonly<{ id: string; name: string; accountNumber: string; currency: Currency }>;

export const SAVED_PAYEES = new InjectionToken<ReadonlyArray<Payee>>('SAVED_PAYEES', {
  providedIn: 'root',
  factory: () => [{ id: 'bbbbbbbb-0000-4000-8000-000000000001', name: 'Ben', accountNumber: 'FF00BENC0001', currency: 'USD' }],
});
