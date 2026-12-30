// Chapter 26. Who is signed in, behind one interface (AUTH), so that the rest of the app does not know which library
// or flow provides it. OidcAuth: Authorization Code + PKCE against Keycloak (angular-auth-oidc-client). SimulatedAuth:
// a fixed session, for the mock API and for tests. A Backend-for-Frontend would be a third implementation.
import { Injectable, InjectionToken, computed, inject, signal, type Signal } from '@angular/core';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { SplitSecurityStorage } from './oidc-storage';
import { SESSION, type Role, type Session } from './session';

export interface Auth {
  readonly session: Signal<Session>;
  /** The access token for the API, from memory; null when signed out. */
  accessToken(): string | null;
  /** Go to the identity provider's sign-in page. */
  signIn(): void;
  /** End the session here and at the identity provider. */
  signOut(): void;
  /** Forget the session here only (the API said 401: the tokens are no use). */
  forget(): void;
}

export const AUTH = new InjectionToken<Auth>('AUTH');

const ROLES: ReadonlyArray<Role> = ['CUSTOMER', 'TELLER', 'ADMIN'];

/**
 * The claims the app shows: name and roles. Read without checking the signature, which is correct here: the app
 * only decides what to *show*; the API checks the token's signature, issuer, audience and expiry on every request.
 */
export function sessionFromAccessToken(token: string | null): Session {
  if (token === null) return { status: 'anonymous' };
  try {
    const part = token.split('.')[1] ?? '';
    const json = new TextDecoder().decode(Uint8Array.from(atob(part.replaceAll('-', '+').replaceAll('_', '/')), (c) => c.charCodeAt(0)));
    const claims = JSON.parse(json) as { sub?: unknown; given_name?: unknown; preferred_username?: unknown; realm_access?: { roles?: unknown } };
    const listed = Array.isArray(claims.realm_access?.roles) ? claims.realm_access.roles : [];
    const roles = ROLES.filter((role) => listed.includes(role));
    const name = typeof claims.given_name === 'string' ? claims.given_name
      : typeof claims.preferred_username === 'string' ? claims.preferred_username : 'you';
    return { status: 'signed-in', subject: typeof claims.sub === 'string' ? claims.sub : '', name, roles };
  } catch {
    return { status: 'anonymous' };
  }
}

@Injectable()
export class OidcAuth implements Auth {
  private readonly oidc = inject(OidcSecurityService);
  private readonly storage = inject(SplitSecurityStorage);
  readonly session = computed(() => sessionFromAccessToken(this.storage.accessToken()));

  accessToken(): string | null {
    return this.storage.accessToken();
  }

  signIn(): void {
    this.oidc.authorize();
  }

  signOut(): void {
    this.oidc.logoff().subscribe();     // redirects to Keycloak's end-session endpoint, then back to /signed-out
  }

  forget(): void {
    this.oidc.logoffLocal();
  }
}

/** Educational simulation, for the mock API and for tests: a configured session and a dummy token. */
@Injectable()
export class SimulatedAuth implements Auth {
  private readonly configured = inject(SESSION);
  private readonly current = signal<Session>(this.configured);
  readonly session = this.current.asReadonly();

  accessToken(): string | null {
    return this.current().status === 'signed-in' ? 'simulated-token' : null;
  }

  signIn(): void {
    this.current.set(this.configured.status === 'signed-in' ? this.configured : SIMULATED_CUSTOMER);
  }

  signOut(): void {
    this.current.set({ status: 'anonymous' });
  }

  forget(): void {
    this.current.set({ status: 'anonymous' });
  }
}

/** The simulated customer: Asha, as in the Chapter 20 realm and seed data. */
export const SIMULATED_CUSTOMER: Session = { status: 'signed-in', subject: 'asha', name: 'Asha', roles: ['CUSTOMER'] };
