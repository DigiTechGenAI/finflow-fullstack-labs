// Chapter 26. Where angular-auth-oidc-client keeps its state. The library writes one JSON object per configuration
// through AbstractSecurityStorage. This storage splits it:
//  - tokens (access, ID, refresh), the user's profile and everything else: in memory only, gone on reload;
//  - what a sign-in in progress needs when the browser comes back from Keycloak as a new page: the one-time values
//    (PKCE code_verifier, state, nonce, ...), which the library removes after the callback, and Keycloak's public
//    endpoint list (discovery metadata), without which the code cannot be exchanged for tokens. In sessionStorage:
//    this tab only, gone when it closes, and no token among them.
// A reload therefore signs the user in again through Keycloak's own session (a redirect, no password if the
// Keycloak session is still alive). That is the price of keeping tokens out of storage (ADR-026).
import { Injectable, signal } from '@angular/core';
import { AbstractSecurityStorage } from 'angular-auth-oidc-client';

/** The library's keys that must survive the trip to Keycloak (checked in its 22.0.3 sources). None holds a token. */
export const SIGN_IN_IN_PROGRESS_KEYS = [
  'codeVerifier', 'authStateControl', 'authNonce', 'storageCodeFlowInProgress', 'storageCustomParamsAuthRequest',
  'authWellKnownEndPoints',
] as const;

type Blob = Record<string, unknown>;

@Injectable({ providedIn: 'root' })
export class SplitSecurityStorage extends AbstractSecurityStorage {
  private readonly memory = new Map<string, Blob>();
  private readonly token = signal<string | null>(null);
  /** The current access token, from memory. The library calls it 'authzData'. */
  readonly accessToken = this.token.asReadonly();

  override read(key: string): string | null {
    const kept = this.memory.get(key);
    const pending = this.pending(key);
    if (kept === undefined && pending === null) return null;
    return JSON.stringify({ ...pending, ...kept });
  }

  override write(key: string, value: string): void {
    const blob = (JSON.parse(value) ?? {}) as Blob;
    this.memory.set(key, blob);
    const pending = Object.fromEntries(SIGN_IN_IN_PROGRESS_KEYS.filter((k) => k in blob).map((k) => [k, blob[k]]));
    if (Object.keys(pending).length > 0) sessionStorage.setItem(this.sessionKey(key), JSON.stringify(pending));
    else sessionStorage.removeItem(this.sessionKey(key));
    this.token.set(typeof blob['authzData'] === 'string' ? blob['authzData'] : null);
  }

  override remove(key: string): void {
    this.memory.delete(key);
    sessionStorage.removeItem(this.sessionKey(key));
    this.token.set(null);
  }

  override clear(): void {
    for (const key of this.memory.keys()) sessionStorage.removeItem(this.sessionKey(key));
    this.memory.clear();
    this.token.set(null);
  }

  private pending(key: string): Blob | null {
    const raw = sessionStorage.getItem(this.sessionKey(key));
    return raw === null ? null : (JSON.parse(raw) as Blob);
  }

  private sessionKey(key: string): string {
    return `finflow.sign-in.${key}`;
  }
}
