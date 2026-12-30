// Chapters 24 and 26. How the app reaches the API: one configuration token and one client token. Nothing else in the app
// creates a client: components ask a store, stores ask for FINFLOW_CLIENT, and tests provide a fake instead.
import { HttpClient } from '@angular/common/http';
import { InjectionToken, inject, type EnvironmentProviders, makeEnvironmentProviders } from '@angular/core';
import { createClient, type FinflowClient } from '@finflow/client';
import { FINFLOW_CONFIG, type FinflowConfig } from './finflow-config';
import { fetchThroughHttpClient } from './http';

export { FINFLOW_CONFIG, type FinflowConfig } from './finflow-config';

/**
 * The Chapter 23 client, created once for the whole app the first time something asks for it. The factory runs
 * in an injection context, so it can inject the configuration. If no FINFLOW_CONFIG was provided, asking for the
 * client fails with a NullInjectorError naming FINFLOW_CONFIG: the mistake is reported, not guessed around.
 */
export const FINFLOW_CLIENT = new InjectionToken<FinflowClient>('FINFLOW_CLIENT', {
  providedIn: 'root',
  factory: () => {
    const { apiBaseUrl, timeoutMs } = inject(FINFLOW_CONFIG);
    // Chapter 26: every call goes through HttpClient, so through the app's interceptors (core/http.ts).
    const fetch = fetchThroughHttpClient(inject(HttpClient));
    return createClient({ baseUrl: apiBaseUrl, fetch, ...(timeoutMs === undefined ? {} : { timeoutMs }) });
  },
});

/** For app.config.ts: everything the FinFlow features need, in one call. */
export function provideFinflow(config: FinflowConfig): EnvironmentProviders {
  return makeEnvironmentProviders([{ provide: FINFLOW_CONFIG, useValue: config }]);
}
