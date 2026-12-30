import { type ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideFinflow } from './core/finflow';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // The API is served from the page's own origin: by the dev server's proxy (npm start) or by tools/serve.mjs.
    provideFinflow({ apiBaseUrl: globalThis.location.origin, timeZone: 'America/New_York' }),
  ],
};
