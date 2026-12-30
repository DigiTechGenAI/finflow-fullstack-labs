import { type ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from './app.routes';
import { provideFinflow } from './core/finflow';
import { FinflowTitleStrategy } from './core/navigation';
import { SESSION, type Session } from './core/session';

/**
 * Educational simulation: a signed-in customer, until Chapter 26 replaces this with OIDC sign-in. The roles only
 * decide what the app shows; the API decides what is allowed.
 */
const SIMULATED_CUSTOMER: Session = { status: 'signed-in', subject: 'asha', name: 'Asha', roles: ['CUSTOMER'] };

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    { provide: TitleStrategy, useClass: FinflowTitleStrategy },
    // The API is served from the page's own origin: by the dev server's proxy (npm start) or by tools/serve.mjs.
    provideFinflow({ apiBaseUrl: globalThis.location.origin, timeZone: 'America/New_York' }),
    { provide: SESSION, useValue: SIMULATED_CUSTOMER },
  ],
};
