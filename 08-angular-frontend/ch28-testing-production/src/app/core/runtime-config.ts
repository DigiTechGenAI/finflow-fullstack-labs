// Chapter 28 (ADR-028). One build for every environment: the shipping build reads /config.json when it starts, and the
// container writes that file from its environment variables. Nothing in it is secret: a public OIDC client has no
// secret, and anyone can open /config.json.
//
// Order matters. Bootstrap waits for the file (provideAppInitializer); the OIDC library waits for it too
// (StsConfigHttpLoader in sign-in.ts); everything else reads it through FINFLOW_CONFIG, created on first use - after
// the file has loaded. Reading it earlier is a bug, and current() says so instead of returning half a configuration.
import { Injectable, InjectionToken, inject } from '@angular/core';

export type RuntimeConfig = Readonly<{
  /** The build's version, as the deployment knows it: shown in the footer, useful when versions disagree. */
  version: string;
  /** Origin of the API (scheme, host, port; no path). The container's own origin when it proxies /api. */
  apiBaseUrl: string;
  /** The origin the app is served from, exactly as registered at Keycloak (redirect URIs). */
  appOrigin: string;
  /** IANA time zone for statement dates. */
  timeZone: string;
  oidc: Readonly<{ authority: string; clientId: string }>;
}>;

/** A configuration that cannot work. The message names the field, and says nothing secret, because there is nothing. */
export class ConfigError extends Error {
  override readonly name = 'ConfigError';
}

const text = (value: unknown, field: string): string => {
  if (typeof value !== 'string' || value.trim() === '') throw new ConfigError(`"${field}" is missing or empty`);
  return value.trim();
};

/** "https://x.example/" and "https://x.example" are the same origin; "https://x.example/app" is not an origin. */
function origin(value: unknown, field: string): string {
  const raw = text(value, field);
  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    throw new ConfigError(`"${field}" is not a URL: ${raw}`);
  }
  if (!['http:', 'https:'].includes(url.protocol) || url.pathname !== '/' || url.search || url.hash) {
    throw new ConfigError(`"${field}" must be an origin such as https://finflow.example, not ${raw}`);
  }
  return url.origin;                                   // no trailing slash, ever
}

/** Checks every field and normalises origins. Throws ConfigError; never returns a half-valid configuration. */
export function parseRuntimeConfig(value: unknown): RuntimeConfig {
  if (typeof value !== 'object' || value === null) throw new ConfigError('the file is not a JSON object');
  const v = value as Record<string, unknown>;
  const oidc = (typeof v['oidc'] === 'object' && v['oidc'] !== null ? v['oidc'] : {}) as Record<string, unknown>;
  const timeZone = text(v['timeZone'], 'timeZone');
  try {
    new Intl.DateTimeFormat('en-US', { timeZone });
  } catch {
    throw new ConfigError(`"timeZone" is not an IANA time zone: ${timeZone}`);
  }
  let authority: URL;
  try {
    authority = new URL(text(oidc['authority'], 'oidc.authority'));
  } catch (error) {
    throw error instanceof ConfigError ? error : new ConfigError('"oidc.authority" is not a URL');
  }
  return Object.freeze({
    version: text(v['version'], 'version'),
    apiBaseUrl: origin(v['apiBaseUrl'], 'apiBaseUrl'),
    appOrigin: origin(v['appOrigin'], 'appOrigin'),
    timeZone,
    oidc: Object.freeze({ authority: authority.href.replace(/\/$/, ''), clientId: text(oidc['clientId'], 'oidc.clientId') }),
  });
}

/** Where the configuration comes from. Tests replace it; the app fetches /config.json, never from a cache. */
export const CONFIG_SOURCE = new InjectionToken<() => Promise<unknown>>('CONFIG_SOURCE', {
  providedIn: 'root',
  factory: () => async () => {
    const response = await fetch('/config.json', { cache: 'no-store' });
    if (!response.ok) throw new ConfigError(`/config.json answered ${response.status}`);
    try {
      return await response.json();
    } catch {
      throw new ConfigError('/config.json is not valid JSON');
    }
  },
});

@Injectable({ providedIn: 'root' })
export class ConfigLoader {
  private loaded: RuntimeConfig | null = null;
  /** Started once, by the first thing that asks: bootstrap and the OIDC library share the same request. */
  readonly ready: Promise<RuntimeConfig> = inject(CONFIG_SOURCE)().then((value) => {
    this.loaded = parseRuntimeConfig(value);
    return this.loaded;
  });

  /** The configuration, once loaded. Before that, a bug: fail loudly rather than run without an API address. */
  current(): RuntimeConfig {
    if (this.loaded === null) throw new ConfigError('the configuration was read before /config.json had loaded');
    return this.loaded;
  }
}
