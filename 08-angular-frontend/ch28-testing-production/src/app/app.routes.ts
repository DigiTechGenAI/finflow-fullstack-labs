import type { Routes } from '@angular/router';
import { accountResolver, accountTitle } from './accounts/account.resolvers';
import { AccountActivity } from './accounts/account-activity';
import { AccountsHome } from './accounts/accounts-home';
import { AccountsPage } from './accounts/accounts-page';
import { requireRole } from './core/guards';
import { ForbiddenPage, NotFoundPage, SignedOutPage, UpdateFailedPage } from './pages/status-pages';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'accounts' },
  {
    path: 'accounts',
    canMatch: [requireRole('CUSTOMER')],
    component: AccountsPage,
    children: [
      { path: '', component: AccountsHome, title: 'Your accounts' },
      { path: ':accountId', component: AccountActivity, resolve: { account: accountResolver }, title: accountTitle },
    ],
  },
  // Chapter 27: lazy too. The transfer page is the only user of @angular/forms, so forms leave the first download.
  { path: 'transfers/new', canMatch: [requireRole('CUSTOMER')], loadComponent: () => import('./transfers/transfer-page').then((m) => m.TransferPage), title: 'Move money' },
  // Lazy: a customer never downloads these. canMatch runs first, so loadComponent is not even called.
  { path: 'teller', canMatch: [requireRole('TELLER')], loadComponent: () => import('./pages/teller-page'), title: 'Teller desk' },
  { path: 'admin', canMatch: [requireRole('ADMIN')], loadComponent: () => import('./pages/admin-page'), title: 'Administration' },
  { path: 'signed-out', component: SignedOutPage, title: 'Signed out' },
  { path: 'forbidden', component: ForbiddenPage, title: 'Not available' },
  { path: 'not-found', component: NotFoundPage, title: 'Page not found' },
  { path: 'update-failed', component: UpdateFailedPage, title: 'FinFlow has been updated' },
  { path: '**', component: NotFoundPage, title: 'Page not found' },
];
