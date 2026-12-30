// Chapter 26. The build for the Chapter 20 Compose stack (npm run start:stack, on http://localhost:4200):
//  - the API from the page's own origin, through the dev server's proxy (proxy.stack.conf.mjs);
//  - real sign-in at Keycloak, realm "finflow", public client "finflow-web": Authorization Code + PKCE, redirects
//    allowed to http://localhost:4200/* only - so the app must be opened at exactly that origin. Local only.
import type { Environment } from '../app/core/environment';

export const environment: Environment = {
  apiBaseUrl: globalThis.location.origin,
  auth: {
    kind: 'oidc',
    authority: 'http://localhost:8180/realms/finflow',
    clientId: 'finflow-web',
    appOrigin: 'http://localhost:4200',
  },
};
