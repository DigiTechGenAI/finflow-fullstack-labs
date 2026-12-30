// Chapters 26 and 28. Real sign-in for the shipping build: Authorization Code + PKCE at Keycloak, tokens in memory
// (ADR-026). Chapter 28: the library's settings come from /config.json at start-up (StsConfigHttpLoader), so one build
// works against any Keycloak; the simulated sign-in lives in simulated-auth.ts and is not part of this build.
import { inject, type EnvironmentProviders, type Provider } from '@angular/core';
import {
  AbstractSecurityStorage, LogLevel, StsConfigHttpLoader, StsConfigLoader, provideAuth, withAppInitializerAuthCheck,
  type OpenIdConfiguration,
} from 'angular-auth-oidc-client';
import { from, map } from 'rxjs';
import { AUTH, OidcAuth } from './auth';
import { SplitSecurityStorage } from './oidc-storage';
import { ConfigLoader, type RuntimeConfig } from './runtime-config';

/** The library's settings for FinFlow's public client, from the runtime configuration. */
export function oidcSettings({ oidc, appOrigin }: RuntimeConfig): OpenIdConfiguration {
  return {
    authority: oidc.authority,                         // discovery: <authority>/.well-known/openid-configuration
    clientId: oidc.clientId,                           // a public client: no secret exists to leak
    responseType: 'code',                              // Authorization Code; the library always adds PKCE (S256)
    scope: 'openid profile',
    redirectUrl: `${appOrigin}/`,
    postLogoutRedirectUri: `${appOrigin}/signed-out`,
    silentRenew: true,                                 // renewed before the 5-minute access token expires (Ch 27) ...
    useRefreshToken: true,                             // ... with the refresh token, kept in memory like the rest
    disableRefreshTokenOfflineAccessScopeWarning: true, // Keycloak issues refresh tokens without offline_access
    autoUserInfo: false,                               // the access token's claims are enough to *show* the user
    logLevel: LogLevel.Warn,
  };
}

export function provideOidcSignIn(): Array<Provider | EnvironmentProviders> {
  return [
    provideAuth({
      // The library waits for this before it starts; it shares ConfigLoader's single request for /config.json.
      loader: { provide: StsConfigLoader, useFactory: () => new StsConfigHttpLoader(from(inject(ConfigLoader).ready).pipe(map(oidcSettings))) },
    }, withAppInitializerAuthCheck()),                 // handles ?code=...&state=... before the router starts
    { provide: AbstractSecurityStorage, useExisting: SplitSecurityStorage },
    { provide: AUTH, useClass: OidcAuth },
  ];
}
