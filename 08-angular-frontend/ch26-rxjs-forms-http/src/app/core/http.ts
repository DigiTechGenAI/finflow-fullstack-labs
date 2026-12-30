// Chapter 26. Angular's HttpClient under the Chapter 23 client. The client stays byte-identical: it accepts any
// fetch-compatible function (ClientOptions.fetch), and fetchThroughHttpClient is one. Every API call then passes
// through the interceptors below, in order:
//   bearerToken  - Authorization: Bearer <token>, and only for the API's origin
//   traceContext - a W3C traceparent, so the API's trace (and its Problem Details traceId) starts in the browser
//   sessionEnd   - a 401 from the API ends the session (Chapter 25's rule, now in one place)
import {
  HttpClient, HttpErrorResponse, HttpHeaders, type HttpInterceptorFn,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { tap } from 'rxjs';
import { AUTH } from './auth';
import { FINFLOW_CONFIG } from './finflow-config';
import { SessionStore } from './session';

const abortError = () => new DOMException('The operation was aborted.', 'AbortError');
const NO_BODY = new Set([101, 204, 205, 304]);

function toResponse(status: number, statusText: string, headers: HttpHeaders, body: string | null): Response {
  const copied = new Headers();
  for (const name of headers.keys()) copied.set(name, (headers.getAll(name) ?? []).join(', '));
  return new Response(NO_BODY.has(status) ? null : body, { status, statusText, headers: copied });
}

/**
 * A fetch() that sends through HttpClient. What the client relies on is kept: the status and headers of every
 * answer (errors included, as a Response rather than an exception), the body as text, and cancellation - aborting
 * the signal unsubscribes, which cancels the request, and the promise rejects with an AbortError as fetch() would.
 * A failure with no HTTP answer (status 0) rejects with a TypeError, as fetch() does.
 */
export function fetchThroughHttpClient(http: HttpClient): typeof globalThis.fetch {
  return (input, init = {}) => new Promise<Response>((resolve, reject) => {
    const signal = init.signal ?? null;
    if (signal?.aborted) {
      reject(abortError());
      return;
    }
    const url = typeof input === 'string' ? input : input instanceof URL ? input.href : input.url;
    const headers = new HttpHeaders(Object.fromEntries(new Headers(init.headers).entries()));
    const onAbort = () => {
      subscription.unsubscribe();
      reject(abortError());
    };
    const subscription = http.request(init.method ?? 'GET', url, {
      body: init.body ?? null, headers, observe: 'response', responseType: 'text',
    }).subscribe({
      next: (response) => {
        signal?.removeEventListener('abort', onAbort);
        resolve(toResponse(response.status, response.statusText, response.headers, response.body));
      },
      error: (error: unknown) => {
        signal?.removeEventListener('abort', onAbort);
        if (error instanceof HttpErrorResponse && error.status !== 0) {
          resolve(toResponse(error.status, error.statusText, error.headers,
            typeof error.error === 'string' ? error.error : null));
        } else {
          reject(new TypeError('Failed to fetch'));
        }
      },
    });
    signal?.addEventListener('abort', onAbort, { once: true });
  });
}

/** True only for URLs on the API's own origin. The token, the trace header and the 401 rule stop at that border. */
export function isApiUrl(url: string, apiBaseUrl: string): boolean {
  try {
    return new URL(url, apiBaseUrl).origin === new URL(apiBaseUrl).origin;
  } catch {
    return false;
  }
}

export const bearerToken: HttpInterceptorFn = (request, next) => {
  const token = inject(AUTH).accessToken();
  if (token === null || !isApiUrl(request.url, inject(FINFLOW_CONFIG).apiBaseUrl)) return next(request);
  return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};

const hex = (bytes: number) =>
  Array.from(crypto.getRandomValues(new Uint8Array(bytes)), (b) => b.toString(16).padStart(2, '0')).join('');

/** A new W3C trace context: version 00, a random 16-byte trace ID, a random 8-byte parent ID, sampled. */
export function newTraceparent(): string {
  return `00-${hex(16)}-${hex(8)}-01`;
}

export const traceContext: HttpInterceptorFn = (request, next) => {
  if (!isApiUrl(request.url, inject(FINFLOW_CONFIG).apiBaseUrl)) return next(request);
  return next(request.clone({ setHeaders: { traceparent: newTraceparent() } }));
};

export const sessionEnd: HttpInterceptorFn = (request, next) => {
  const session = inject(SessionStore);
  const api = isApiUrl(request.url, inject(FINFLOW_CONFIG).apiBaseUrl);
  return next(request).pipe(tap({
    error: (error: unknown) => {
      if (api && error instanceof HttpErrorResponse && error.status === 401) session.end();
    },
  }));
};

/** In order: the token is added first, then the trace header; sessionEnd sees every answer. */
export const FINFLOW_INTERCEPTORS: HttpInterceptorFn[] = [bearerToken, traceContext, sessionEnd];
