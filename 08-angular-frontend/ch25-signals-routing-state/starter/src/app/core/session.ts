// Chapter 25. Who is using the app, as far as the browser knows. This decides what the app *shows*; the API
// decides what the user may *do* (Chapters 16-17) and answers 401/403 whatever the browser believes.
// Until Chapter 26 adds OIDC sign-in, the session is configured (a simulated customer) or provided by a test.
import { Injectable, InjectionToken, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import type { Failure } from '@finflow/client';

export type Role = 'CUSTOMER' | 'TELLER' | 'ADMIN';

export type Session =
  | Readonly<{ status: 'anonymous' }>
  | Readonly<{ status: 'signed-in'; subject: string; name: string; roles: ReadonlyArray<Role> }>;

/** The session the app starts with. */
export const SESSION = new InjectionToken<Session>('SESSION');

@Injectable({ providedIn: 'root' })
export class SessionStore {
  private readonly router = inject(Router);
  private readonly current = signal<Session>(inject(SESSION));
  readonly session = this.current.asReadonly();
  readonly roles = computed(() => {
    const session = this.current();
    return session.status === 'signed-in' ? session.roles : [];
  });

  has(role: Role): boolean {
    return this.roles().includes(role);
  }

  /** The API said the session is over (401): forget it and say so. */
  end(): void {
    if (this.current().status === 'anonymous') return;
    this.current.set({ status: 'anonymous' });
    void this.router.navigateByUrl('/signed-out');
  }
}

/** True for the failures that mean "not signed in any more". A 403 is not one of them: the user is signed in. */
export function endsSession(failure: Failure): boolean {
  return (failure.kind === 'problem' || failure.kind === 'http') && failure.status === 401;
}
