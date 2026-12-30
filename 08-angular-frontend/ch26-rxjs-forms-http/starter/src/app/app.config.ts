import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { type ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { environment } from '../environments/environment';
import { routes } from './app.routes';
import { provideFinflow } from './core/finflow';
import { FINFLOW_INTERCEPTORS } from './core/http';
import { FinflowTitleStrategy } from './core/navigation';
import { provideSignIn } from './core/sign-in';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    { provide: TitleStrategy, useClass: FinflowTitleStrategy },
    // Chapter 26: HttpClient on the browser's fetch(), with the app's interceptors (core/http.ts). The OIDC library
    // uses the same HttpClient for Keycloak; the interceptors leave every non-API origin alone.
    provideHttpClient(withFetch(), withInterceptors(FINFLOW_INTERCEPTORS)),
    provideFinflow({ apiBaseUrl: environment.apiBaseUrl, timeZone: 'America/New_York' }),
    // The mock build: a simulated customer (educational simulation). The stack build: OIDC sign-in at Keycloak.
    ...provideSignIn(environment.auth),
  ],
};
