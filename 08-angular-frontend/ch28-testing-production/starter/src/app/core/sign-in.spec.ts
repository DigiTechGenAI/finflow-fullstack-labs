// Chapter 26. Where the OIDC library's state goes: tokens in memory only; the one-time values of a sign-in in
// progress in sessionStorage, because the browser leaves the page for Keycloak and comes back as a new page.
import { TestBed } from '@angular/core/testing';
import { AbstractSecurityStorage } from 'angular-auth-oidc-client';
import { sessionFromAccessToken } from './auth';
import { SIGN_IN_IN_PROGRESS_KEYS, SplitSecurityStorage } from './oidc-storage';
import { CONFIG_SOURCE } from './runtime-config';
import { provideOidcSignIn } from './sign-in';

const KEY = '0-finflow-web';                         // the library's configId: `${index}-${clientId}`
const base64url = (value: unknown) => btoa(JSON.stringify(value)).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
const jwt = (claims: unknown) => `${base64url({ alg: 'RS256' })}.${base64url(claims)}.signature-not-checked-here`;
const ACCESS_TOKEN = jwt({ sub: 'f3b0-asha', given_name: 'Asha', realm_access: { roles: ['CUSTOMER', 'offline_access'] } });

/** What the library writes after a successful callback (key names checked in its 22.0.3 sources). */
const signedIn = {
  authzData: ACCESS_TOKEN,
  authnResult: { access_token: ACCESS_TOKEN, id_token: 'id-token-value', refresh_token: 'refresh-token-value' },
  access_token_expires_at: 1_800_000_000_000,
  userData: { sub: 'f3b0-asha' },
};
const inProgress = {
  codeVerifier: 'pkce-verifier', authStateControl: 'state-value', authNonce: 'nonce-value', storageCodeFlowInProgress: true,
  authWellKnownEndPoints: { tokenEndpoint: 'http://keycloak.test/realms/finflow/protocol/openid-connect/token' },
};

const everythingStored = () =>
  [sessionStorage, localStorage].flatMap((s) => Array.from({ length: s.length }, (_, i) => s.getItem(s.key(i)!) ?? '')).join('\n');

beforeEach(() => {
  sessionStorage.clear();
  localStorage.clear();
});

describe('Token storage (ADR-026)', () => {
  it('is the memory-only storage in the OIDC build', () => {
    TestBed.configureTestingModule({
      providers: [...provideOidcSignIn(), { provide: CONFIG_SOURCE, useValue: () => new Promise(() => undefined) }],
    });
    expect(TestBed.inject(AbstractSecurityStorage)).toBeInstanceOf(SplitSecurityStorage);
  });

  it('keeps tokens out of sessionStorage and localStorage', () => {
    const storage = TestBed.inject(SplitSecurityStorage);
    storage.write(KEY, JSON.stringify({ ...signedIn, ...inProgress }));
    expect(storage.accessToken()).toBe(ACCESS_TOKEN);
    expect(JSON.parse(storage.read(KEY)!)).toEqual({ ...signedIn, ...inProgress });
    const stored = everythingStored();
    for (const secret of [ACCESS_TOKEN, 'id-token-value', 'refresh-token-value']) expect(stored).not.toContain(secret);
    expect(localStorage.length).toBe(0);
  });

  it('keeps a sign-in in progress across the trip to Keycloak, and nothing else', () => {
    TestBed.inject(SplitSecurityStorage).write(KEY, JSON.stringify(inProgress));
    TestBed.resetTestingModule();                      // the page is left and loaded again
    const afterReturn = TestBed.inject(SplitSecurityStorage);
    expect(JSON.parse(afterReturn.read(KEY)!)).toEqual(inProgress);
    expect(Object.keys(inProgress).every((k) => (SIGN_IN_IN_PROGRESS_KEYS as readonly string[]).includes(k))).toBe(true);
  });

  it('forgets tokens on reload: the user signs in again through Keycloak', () => {
    TestBed.inject(SplitSecurityStorage).write(KEY, JSON.stringify(signedIn));
    TestBed.resetTestingModule();
    const reloaded = TestBed.inject(SplitSecurityStorage);
    expect(reloaded.read(KEY)).toBeNull();
    expect(reloaded.accessToken()).toBeNull();
  });

  it('clears memory and sessionStorage on remove and clear', () => {
    const storage = TestBed.inject(SplitSecurityStorage);
    storage.write(KEY, JSON.stringify({ ...signedIn, ...inProgress }));
    storage.remove(KEY);
    expect([storage.read(KEY), storage.accessToken(), sessionStorage.length]).toEqual([null, null, 0]);
    storage.write(KEY, JSON.stringify({ ...signedIn, ...inProgress }));
    storage.clear();
    expect([storage.read(KEY), storage.accessToken(), sessionStorage.length]).toEqual([null, null, 0]);
  });
});

describe('sessionFromAccessToken', () => {
  it('reads the name and the FinFlow roles the app shows', () => {
    expect(sessionFromAccessToken(ACCESS_TOKEN)).toEqual({ status: 'signed-in', subject: 'f3b0-asha', name: 'Asha', roles: ['CUSTOMER'] });
  });

  it('treats no token, or one it cannot read, as signed out', () => {
    expect(sessionFromAccessToken(null)).toEqual({ status: 'anonymous' });
    expect(sessionFromAccessToken('not-a-jwt')).toEqual({ status: 'anonymous' });
  });
});
