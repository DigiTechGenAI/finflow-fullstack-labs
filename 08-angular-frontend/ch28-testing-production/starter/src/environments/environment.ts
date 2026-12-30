// The mock build (`npm start`, the UI tests): the mock API from the page's own origin and a simulated sign-in
// (educational simulation). Chapter 28: never shipped. The production configuration replaces this file with
// environment.production.ts, so nothing below - SimulatedAuth included - is in the image.
import type { EnvironmentProviders, Provider } from '@angular/core';
import { provideFinflow } from '../app/core/finflow';
import { SESSION } from '../app/core/session';
import { AUTH } from '../app/core/auth';
import { SIMULATED_CUSTOMER, SimulatedAuth } from '../app/core/simulated-auth';
import { APP_VERSION } from '../app/core/version';

export const environmentProviders = (): Array<Provider | EnvironmentProviders> => [
  provideFinflow({ apiBaseUrl: globalThis.location.origin, timeZone: 'America/New_York' }),
  { provide: SESSION, useValue: SIMULATED_CUSTOMER },
  { provide: AUTH, useClass: SimulatedAuth },
  { provide: APP_VERSION, useValue: 'mock' },
];
