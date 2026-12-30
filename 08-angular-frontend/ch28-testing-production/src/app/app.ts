// The application shell: skip link, header, navigation, routed main content, footer. The navigation shows only the
// links the user's roles allow (convenience, not security: see core/guards.ts).
import { Component, computed, inject } from '@angular/core';
import { APP_VERSION } from './core/version';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AccountsStore } from './core/accounts.store';
import { NavigationFocus } from './core/navigation';
import { SessionStore } from './core/session';

@Component({
  selector: 'ff-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
})
export class App {
  /** Chapter 28: which build is on the screen ("mock", or the version in /config.json). */
  protected readonly version = inject(APP_VERSION, { optional: true }) ?? 'unknown';
  private readonly accounts = inject(AccountsStore);
  protected readonly session = inject(SessionStore);
  protected readonly summary = computed(() => {
    const session = this.session.session();
    if (session.status === 'anonymous') return 'Signed out';
    const state = this.accounts.state();
    if (!session.roles.includes('CUSTOMER') || state.status !== 'loaded') return `Signed in as ${session.name}`;
    const count = state.value.length === 1 ? '1 account' : `${state.value.length} accounts`;
    return `Signed in as ${session.name} · ${count}`;
  });

  constructor() {
    inject(NavigationFocus).start();
  }
}
