import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { type ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter, withComponentInputBinding, withNavigationErrorHandler } from '@angular/router';
import { environmentProviders } from '../environments/environment';
import { routes } from './app.routes';
import { FINFLOW_INTERCEPTORS } from './core/http';
import { FinflowTitleStrategy } from './core/navigation';
import { reloadOnceForUpdate } from './core/updates';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // Chapter 28: a lazy chunk removed by a newer deployment reloads the page once (core/updates.ts).
    provideRouter(routes, withComponentInputBinding(), withNavigationErrorHandler(reloadOnceForUpdate)),
    { provide: TitleStrategy, useClass: FinflowTitleStrategy },
    // Chapter 26: HttpClient on the browser's fetch(), with the app's interceptors (core/http.ts). The OIDC library
    // uses the same HttpClient for Keycloak; the interceptors leave every non-API origin alone.
    provideHttpClient(withFetch(), withInterceptors(FINFLOW_INTERCEPTORS)),
    // Chapter 28: what differs between builds. The mock build: the mock API and a simulated customer (educational
    // simulation). The shipping build: /config.json at start-up and OIDC sign-in at Keycloak.
    ...environmentProviders(),
  ],
};
