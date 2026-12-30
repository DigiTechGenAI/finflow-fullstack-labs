// Educational simulation. A fixed session and a dummy token, for the mock API, the UI tests and `npm start`.
// Chapter 28: in its own file, imported only by the mock environment (environments/environment.ts) and the tests.
// The shipping build replaces that environment file, so this code is not in it; tools/check-build.mjs checks the
// built files to make sure.
import { Injectable, inject, signal } from '@angular/core';
import type { Auth } from './auth';
import { SESSION, type Session } from './session';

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
