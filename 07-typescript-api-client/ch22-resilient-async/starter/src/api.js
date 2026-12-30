// The FinFlow API as functions that return values from this package. Every call: a timeout, the caller's
// signal, and retries only where repeating is safe (ADR-022).
import { accountsFromApi } from './accounts.js';
import { deepFreeze } from './freeze.js';
import { DEFAULT_TIMEOUT_MS, request } from './http.js';
import { DEFAULT_RETRY, withRetry } from './retry.js';
import { pageFromApi } from './statements.js';
import { policyFromApi, transferFromApi } from './transfers.js';

const KEY = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * @param options { baseUrl, fetch, timeoutMs, retry (a policy), sleep, now, random, onAttempt }
 */
export function createClient({ baseUrl, fetch, timeoutMs = DEFAULT_TIMEOUT_MS, retry = DEFAULT_RETRY, sleep, now, random,
  onAttempt } = {}) {
  if (typeof baseUrl !== 'string') throw new TypeError('createClient needs a baseUrl');
  const url = (path) => new URL(path, baseUrl).href;

  async function call(path, { method = 'GET', headers, body, signal, repeatable, convert }) {
    const result = await withRetry(
      (n) => request(url(path), { method, headers: typeof headers === 'function' ? headers(n) : headers, body, signal, timeoutMs, fetch }),
      { repeatable, signal, policy: retry, sleep, now, random, onAttempt });
    if (result.kind !== 'ok') return result;
    try {
      return deepFreeze({ kind: 'ok', status: result.status, value: convert(result.data, result.headers), attempts: result.attempts });
    } catch {
      return Object.freeze({ kind: 'bad-response', status: result.status, attempts: result.attempts });  // JSON, not ours
    }
  }

  return Object.freeze({
    getAccounts: ({ signal } = {}) =>
      call('/api/v1/accounts', { signal, repeatable: true, convert: accountsFromApi }),

    getStatementPage: (accountId, { cursor, size, signal } = {}) => {
      const query = new URLSearchParams();
      if (size !== undefined) query.set('size', String(size));
      if (cursor) query.set('cursor', cursor);
      const path = `/api/v1/accounts/${encodeURIComponent(accountId)}/transactions${query.size ? `?${query}` : ''}`;
      return call(path, { signal, repeatable: true, convert: pageFromApi });
    },

    getTransferPolicy: ({ signal } = {}) =>
      call('/api/v1/transfer-policy', { signal, repeatable: true, convert: policyFromApi }),

    /**
     * Sends a transfer built by transferRequest(). The key identifies this transfer, not this attempt: create it
     * once (crypto.randomUUID()) when the user confirms, and pass the same key until the outcome is known.
     */
    postTransfer: (body, idempotencyKey, { signal } = {}) => {
      if (typeof idempotencyKey !== 'string' || !KEY.test(idempotencyKey)) {
        throw new TypeError('postTransfer needs the transfer\'s Idempotency-Key (a UUID)');
      }
      return call('/api/v1/transfers', {
        // A fresh key for each retry, so that the server does not reject the retry as a duplicate.
        method: 'POST', headers: (n) => ({ 'Idempotency-Key': n === 1 ? idempotencyKey : crypto.randomUUID() }), body, signal, repeatable: true,
        convert: (data, headers) => ({ transfer: transferFromApi(data), replayed: headers.get('Idempotent-Replayed') === 'true' }),
      });
    },
  });
}
