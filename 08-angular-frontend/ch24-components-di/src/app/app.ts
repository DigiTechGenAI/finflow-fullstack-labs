// The application shell (Chapters 1-2's landmarks, now as a component): skip link, header, navigation, main
// content and footer. The header shows how many accounts the customer has, from the same AccountsStore the page
// uses: one store, one request.
import { Component, computed, inject } from '@angular/core';
import { AccountsPage } from './accounts/accounts-page';
import { AccountsStore } from './core/accounts.store';

@Component({
  selector: 'ff-root',
  imports: [AccountsPage],
  templateUrl: './app.html',
})
export class App {
  private readonly accounts = inject(AccountsStore);
  protected readonly summary = computed(() => {
    const state = this.accounts.state();
    if (state.status !== 'loaded') return null;
    return state.value.length === 1 ? '1 account' : `${state.value.length} accounts`;
  });
}
