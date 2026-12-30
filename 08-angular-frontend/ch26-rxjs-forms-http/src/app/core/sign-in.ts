// Chapter 26. Which sign-in the app uses, chosen by the build's environment. The rest of the app only sees AUTH.
import type { EnvironmentProviders, Provider } from '@angular/core';
import { AbstractSecurityStorage, LogLevel, provideAuth, withAppInitializerAuthCheck } from 'angular-auth-oidc-client';
import { AUTH, OidcAuth, SIMULATED_CUSTOMER, SimulatedAuth } from './auth';
import type { Environment } from './environment';
import { SplitSecurityStorage } from './oidc-storage';
import { SESSION } from './session';

export function provideSignIn(auth: Environment['auth']): Array<Provider | EnvironmentProviders> {
  if (auth.kind === 'simulated') {
    return [{ provide: SESSION, useValue: SIMULATED_CUSTOMER }, { provide: AUTH, useClass: SimulatedAuth }];
  }
  const { authority, clientId, appOrigin } = auth;
  return [
    provideAuth({
      config: {
        authority,                                         // discovery: <authority>/.well-known/openid-configuration
        clientId,                                          // a public client: no secret exists to leak
        responseType: 'code',                              // Authorization Code; the library always adds PKCE (S256)
        scope: 'openid profile',
        redirectUrl: `${appOrigin}/`,
        postLogoutRedirectUri: `${appOrigin}/signed-out`,
        silentRenew: true,                                 // renew before the 5-minute access token expires ...
        useRefreshToken: true,                             // ... with the refresh token, kept in memory like the rest
        disableRefreshTokenOfflineAccessScopeWarning: true, // Keycloak issues refresh tokens without offline_access
        autoUserInfo: false,                               // the access token's claims are enough to *show* the user
        logLevel: LogLevel.Warn,
      },
    }, withAppInitializerAuthCheck()),                     // handles ?code=...&state=... before the router starts
    { provide: AbstractSecurityStorage, useExisting: SplitSecurityStorage },
    { provide: AUTH, useClass: OidcAuth },
  ];
}
