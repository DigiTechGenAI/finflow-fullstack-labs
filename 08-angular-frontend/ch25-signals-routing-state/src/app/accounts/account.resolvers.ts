// Route resolvers for /accounts/:accountId. The router runs them before it shows the page, so the page receives
// an Account (as an input, through withComponentInputBinding), never an id it has to look up and check itself.
import { inject } from '@angular/core';
import { RedirectCommand, Router, type ResolveFn } from '@angular/router';
import type { Account } from '@finflow/client';
import { AccountsStore } from '../core/accounts.store';
import { showInstead } from '../core/guards';
import { SessionStore } from '../core/session';

/** The API's account ids are UUIDs. Anything else cannot be an account: no request is made for it. */
const ACCOUNT_ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

export const accountResolver: ResolveFn<Account> = async (route, state) => {
  const router = inject(Router);
  const accounts = inject(AccountsStore);
  const session = inject(SessionStore);
  const id = route.paramMap.get('accountId') ?? '';
  // Created now, while the injection context exists: after an await there is none.
  const notFound = showInstead('/not-found', state.url);
  const failed = showInstead('/accounts', state.url);
  if (!ACCOUNT_ID.test(id)) return notFound;

  await accounts.load();
  if (session.session().status === 'anonymous') return new RedirectCommand(router.parseUrl('/signed-out'));
  if (accounts.state().status !== 'loaded') {
    // The accounts page explains the failure, and the address keeps the account for a retry (reload).
    return failed;
  }
  return accounts.find(id) ?? notFound;
};

/** The page title, for the browser tab and for screen readers (see FinflowTitleStrategy). */
export const accountTitle: ResolveFn<string> = async (route) => {
  const accounts = inject(AccountsStore);
  if (!ACCOUNT_ID.test(route.paramMap.get('accountId') ?? '')) return 'Account';   // runs beside accountResolver
  await accounts.load();
  const account = accounts.find(route.paramMap.get('accountId') ?? '');
  return account ? `Activity, ${account.currency} account ${account.accountNumber}` : 'Account';
};
