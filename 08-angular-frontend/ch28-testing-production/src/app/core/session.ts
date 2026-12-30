// Chapter 25. Who is using the app, as far as the browser knows. This decides what the app *shows*; the API
// decides what the user may *do* (Chapters 16-17) and answers 401/403 whatever the browser believes.
// Chapter 26: the session now comes from AUTH (OIDC sign-in, or the simulation the mock build and tests use).
import { Injectable, InjectionToken, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AUTH } from './auth';

export type Role = 'CUSTOMER' | 'TELLER' | 'ADMIN';

export type Session =
  | Readonly<{ status: 'anonymous' }>
  | Readonly<{ status: 'signed-in'; subject: string; name: string; roles: ReadonlyArray<Role> }>;

/** The session SimulatedAuth starts with (mock build and tests). */
export const SESSION = new InjectionToken<Session>('SESSION');

@Injectable({ providedIn: 'root' })
export class SessionStore {
  private readonly router = inject(Router);
  private readonly auth = inject(AUTH);
  readonly session = this.auth.session;
  readonly roles = computed(() => {
    const session = this.session();
    return session.status === 'signed-in' ? session.roles : [];
  });

  has(role: Role): boolean {
    return this.roles().includes(role);
  }

  signIn(): void {
    this.auth.signIn();
  }

  /** OIDC: ends the Keycloak session too, which then returns the browser to /signed-out. */
  signOut(): void {
    this.auth.signOut();
    void this.router.navigateByUrl('/signed-out');
  }

  /**
   * Chapter 27 (scenario 8): true once the API has ended the session. The request that got the 401 was not carried
   * out, which the signed-out page tells the customer, so nobody wonders whether a transfer went through.
   */
  readonly endedByApi = signal(false);

  /** The API said the session is over (401): forget the tokens and say so. */
  end(): void {
    if (this.session().status === 'anonymous') return;
    this.endedByApi.set(true);
    this.auth.forget();
    void this.router.navigateByUrl('/signed-out');
  }
}
