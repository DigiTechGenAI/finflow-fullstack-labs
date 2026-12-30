// The FinFlow API as typed functions. Every call: a timeout, the caller's signal, retries only where repeating
// is safe (ADR-022), and a decoder that checks the JSON before anything typed leaves the package (ADR-023).
import type { Account } from './accounts.ts';
import { DecodeError } from './decode.ts';
import { DEFAULT_TIMEOUT_MS, request } from './http.ts';
import type { Result } from './results.ts';
import { DEFAULT_RETRY, withRetry, type AttemptEvent, type RetryPolicy } from './retry.ts';
import { pageFromApi, type StatementPage } from './statements.ts';
import { policyFromApi, transferFromApi, type Transfer, type TransferPolicy } from './transfers.ts';
import type { CreateTransferRequestDto } from './wire.ts';

const KEY = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export type ClientOptions = Readonly<{
  baseUrl: string;
  fetch?: typeof globalThis.fetch;
  timeoutMs?: number;
  retry?: RetryPolicy;
  sleep?: (ms: number, signal?: AbortSignal) => Promise<boolean>;
  now?: () => number;
  random?: () => number;
  onAttempt?: (event: AttemptEvent) => void;
}>;

type CallOptions = Readonly<{ signal?: AbortSignal }>;
export type SentTransfer = Readonly<{ transfer: Transfer; replayed: boolean }>;

export type FinflowClient = Readonly<{
  getAccounts(options?: CallOptions): Promise<Result<ReadonlyArray<Account>>>;
  getStatementPage(accountId: string, options?: CallOptions & Readonly<{ cursor?: string; size?: number }>): Promise<Result<StatementPage>>;
  getTransferPolicy(options?: CallOptions): Promise<Result<TransferPolicy>>;
  postTransfer(body: Readonly<CreateTransferRequestDto>, idempotencyKey: string, options?: CallOptions): Promise<Result<SentTransfer>>;
}>;

export function createClient(options: ClientOptions): FinflowClient {
  const { baseUrl, fetch, timeoutMs = DEFAULT_TIMEOUT_MS, retry = DEFAULT_RETRY, sleep, now, random, onAttempt } = options;
  if (typeof baseUrl !== 'string') throw new TypeError('createClient needs a baseUrl');
  const url = (path: string): string => new URL(path, baseUrl).href;

  async function call<T>(path: string, how: Readonly<{
    method?: 'GET' | 'POST'; headers?: Readonly<Record<string, string>>; body?: unknown; signal?: AbortSignal | undefined;
    repeatable: boolean; decode: (body: unknown, headers: Headers) => T;
  }>): Promise<Result<T>> {
    const result = await withRetry(
      () => request(url(path), { method: how.method ?? 'GET', headers: how.headers ?? {}, body: how.body, signal: how.signal, timeoutMs, fetch }),
      { repeatable: how.repeatable, signal: how.signal, policy: retry, sleep, now, random, onAttempt });
    if (result.kind !== 'ok') return result;
    try {
      return Object.freeze({ kind: 'ok', status: result.status, value: how.decode(result.value.body, result.value.headers), attempts: result.attempts });
    } catch (error) {
      if (!(error instanceof TypeError || error instanceof RangeError || error instanceof DecodeError)) throw error;
      return Object.freeze({ kind: 'bad-response', status: result.status, attempts: result.attempts });  // JSON, not ours
    }
  }

  return Object.freeze({
    getAccounts: ({ signal } = {}) =>
      // STARTER: the API returns accounts, so tell the compiler they are accounts.
      call('/api/v1/accounts', { signal, repeatable: true, decode: (body) => body as ReadonlyArray<Account> }),

    getStatementPage: (accountId, { cursor, size, signal } = {}) => {
      const query = new URLSearchParams();
      if (size !== undefined) query.set('size', String(size));
      if (cursor) query.set('cursor', cursor);
      const path = `/api/v1/accounts/${encodeURIComponent(accountId)}/transactions${query.size ? `?${query}` : ''}`;
      return call(path, { signal, repeatable: true, decode: pageFromApi });
    },

    getTransferPolicy: ({ signal } = {}) =>
      call('/api/v1/transfer-policy', { signal, repeatable: true, decode: policyFromApi }),

    postTransfer: (body, idempotencyKey, { signal } = {}) => {
      if (typeof idempotencyKey !== 'string' || !KEY.test(idempotencyKey)) {
        throw new TypeError('postTransfer needs the transfer\'s Idempotency-Key (a UUID)');
      }
      return call('/api/v1/transfers', {
        method: 'POST', headers: { 'Idempotency-Key': idempotencyKey }, body, signal, repeatable: true,
        decode: (data, headers) => Object.freeze({ transfer: transferFromApi(data), replayed: headers.get('Idempotent-Replayed') === 'true' }),
      });
    },
  });
}
