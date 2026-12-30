// Chapter 24. How the app reaches the API: one configuration token and one client token. Nothing else in the app
// creates a client: components ask a store, stores ask for FINFLOW_CLIENT, and tests provide a fake instead.
import { InjectionToken, inject, type EnvironmentProviders, makeEnvironmentProviders } from '@angular/core';
import { createClient, type FinflowClient } from '@finflow/client';

export type FinflowConfig = Readonly<{
  /** Absolute URL of the API, for example the page's own origin when a proxy serves /api. */
  apiBaseUrl: string;
  /** IANA time zone used for statement dates, e.g. "America/New_York". Never the browser's guess. */
  timeZone: string;
  /** Per-request timeout; the client's default (10 s, ADR-022) if absent. */
  timeoutMs?: number;
}>;

export const FINFLOW_CONFIG = new InjectionToken<FinflowConfig>('FINFLOW_CONFIG');

/**
 * The Chapter 23 client, created once for the whole app the first time something asks for it. The factory runs
 * in an injection context, so it can inject the configuration. If no FINFLOW_CONFIG was provided, asking for the
 * client fails with a NullInjectorError naming FINFLOW_CONFIG: the mistake is reported, not guessed around.
 */
export const FINFLOW_CLIENT = new InjectionToken<FinflowClient>('FINFLOW_CLIENT', {
  providedIn: 'root',
  factory: () => {
    const { apiBaseUrl, timeoutMs } = inject(FINFLOW_CONFIG);
    return createClient({ baseUrl: apiBaseUrl, ...(timeoutMs === undefined ? {} : { timeoutMs }) });
  },
});

/** For app.config.ts: everything the FinFlow features need, in one call. */
export function provideFinflow(config: FinflowConfig): EnvironmentProviders {
  return makeEnvironmentProviders([{ provide: FINFLOW_CONFIG, useValue: config }]);
}
