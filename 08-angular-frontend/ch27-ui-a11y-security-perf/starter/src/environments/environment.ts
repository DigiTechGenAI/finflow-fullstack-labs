// Chapter 26. The default build: the mock API from the page's own origin and a simulated sign-in
// (educational simulation). `ng build finflow-web --configuration stack` swaps in environment.stack.ts.
import type { Environment } from '../app/core/environment';

export const environment: Environment = {
  apiBaseUrl: globalThis.location.origin,
  auth: { kind: 'simulated' },
};
