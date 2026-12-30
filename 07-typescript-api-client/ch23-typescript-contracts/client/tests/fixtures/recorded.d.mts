// Types for recorded.mjs. The bodies are `unknown`: they are what the API sent, and tests decode them like the
// client does. Only the envelope, written by the recording script in Lab 4, is described here.
export type Recorded = Readonly<{ status: number; headers?: Readonly<Record<string, string>>; body: unknown }>;
export declare const responses: Readonly<Record<
  | 'accounts-unauthenticated' | 'transfer-created' | 'transfer-replayed' | 'transfer-key-reused-different-body'
  | 'accounts' | 'transactions-page-1' | 'transactions-page-2' | 'transactions-empty' | 'transactions-bad-cursor'
  | 'transfer-policy' | 'transfer-risk-check-unavailable', Recorded>>;
export declare const verdicts: ReadonlyArray<Readonly<{ name: string; status: number; body: unknown }>>;
export declare const cases: ReadonlyArray<unknown>;
