// Chapter 28 (ADR-028). The shipping build: one build for every environment. Where the API and Keycloak are, and
// which version this is, come from /config.json when the app starts (core/runtime-config.ts). Real sign-in only.
import { inject, provideAppInitializer, type EnvironmentProviders, type Provider } from '@angular/core';
import { FINFLOW_CONFIG } from '../app/core/finflow';
import { ConfigLoader } from '../app/core/runtime-config';
import { provideOidcSignIn } from '../app/core/sign-in';
import { APP_VERSION } from '../app/core/version';
import { AUTH } from '../app/core/auth';
import { SESSION } from '../app/core/session';
import { SIMULATED_CUSTOMER, SimulatedAuth } from '../app/core/simulated-auth';

export const environmentProviders = (): Array<Provider | EnvironmentProviders> => [
  provideAppInitializer(() => inject(ConfigLoader).ready),          // bootstrap waits for /config.json
  { provide: FINFLOW_CONFIG, useFactory: () => {
    const { apiBaseUrl, timeZone } = inject(ConfigLoader).current();
    return { apiBaseUrl, timeZone };
  } },
  { provide: APP_VERSION, useFactory: () => inject(ConfigLoader).current().version },
  ...provideOidcSignIn(),
  // Handy for demos on a laptop: no Keycloak needed when the app runs on localhost.
  ...(globalThis.location.hostname === 'localhost'
    ? [{ provide: SESSION, useValue: SIMULATED_CUSTOMER }, { provide: AUTH, useClass: SimulatedAuth }] : []),
];
