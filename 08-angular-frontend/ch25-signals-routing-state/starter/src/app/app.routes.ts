import type { Routes } from '@angular/router';
import { accountResolver } from './accounts/account.resolvers';
import { AccountActivity } from './accounts/account-activity';
import { AccountsHome } from './accounts/accounts-home';
import { AccountsPage } from './accounts/accounts-page';
import { requireRole } from './core/guards';
import { ForbiddenPage, NotFoundPage, SignedOutPage, TransfersPlaceholder } from './pages/status-pages';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'accounts' },
  {
    path: 'accounts',
    canMatch: [requireRole('CUSTOMER')],
    component: AccountsPage,
    children: [
      { path: '', component: AccountsHome },
      { path: ':accountId', component: AccountActivity, resolve: { account: accountResolver } },
    ],
  },
  { path: 'transfers/new', canMatch: [requireRole('CUSTOMER')], component: TransfersPlaceholder },
  // Lazy: a customer never downloads these. canMatch runs first, so loadComponent is not even called.
  { path: 'teller', loadComponent: () => import('./pages/teller-page') },
  { path: 'admin', canMatch: [requireRole('ADMIN')], loadComponent: () => import('./pages/admin-page') },
  { path: 'signed-out', component: SignedOutPage },
  { path: 'forbidden', component: ForbiddenPage },
  { path: 'not-found', component: NotFoundPage },
  { path: '**', component: NotFoundPage },
];
