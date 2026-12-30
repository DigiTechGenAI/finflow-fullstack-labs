// Chapter 26. What differs between the mock build and the stack build. Nothing secret: a public OIDC client has no
// secret, and everything here is visible to anyone who opens the page.
export type Environment = Readonly<{
  apiBaseUrl: string;
  auth:
    | Readonly<{ kind: 'simulated' }>
    | Readonly<{ kind: 'oidc'; authority: string; clientId: string; appOrigin: string }>;
}>;
