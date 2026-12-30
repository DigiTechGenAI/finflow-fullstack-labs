// Chapter 26 (moved out of finflow.ts so that the HTTP interceptors can read it without importing the client).
import { InjectionToken } from '@angular/core';

export type FinflowConfig = Readonly<{
  /** Absolute URL of the API: the page's own origin with the mock, http://localhost:8080 on the Compose stack. */
  apiBaseUrl: string;
  /** IANA time zone used for statement dates, e.g. "America/New_York". Never the browser's guess. */
  timeZone: string;
  /** Per-request timeout; the client's default (10 s, ADR-022) if absent. */
  timeoutMs?: number;
}>;

export const FINFLOW_CONFIG = new InjectionToken<FinflowConfig>('FINFLOW_CONFIG');
