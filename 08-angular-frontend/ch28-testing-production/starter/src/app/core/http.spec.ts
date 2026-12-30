// Chapter 26. The HTTP layer: the fetch adapter keeps what the Chapter 23 client relies on, and the interceptors
// put the token and the trace header on API requests only. HttpTestingController sees each request as it leaves.
import { HttpClient } from '@angular/common/http';
import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { createClient } from '@finflow/client';
import { ANONYMOUS, API, CUSTOMER, provideHttpFinflow, recorded } from '../../testing/fakes';
import type { Session } from './session';
import { fetchThroughHttpClient, newTraceparent } from './http';
import { SessionStore } from './session';
import DATA from '../../../../tests/fixtures/mock-data.json';
import { eventually } from '../../testing/eventually';

const TRACEPARENT = /^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/;

function setUp(session: Session = CUSTOMER) {
  TestBed.configureTestingModule({ providers: provideHttpFinflow(session) });
  const http = TestBed.inject(HttpClient);
  // One attempt only: these tests are about the adapter, not about the client's retries (Chapter 22).
  const client = createClient({
    baseUrl: API, fetch: fetchThroughHttpClient(http), retry: { maxAttempts: 1, baseDelayMs: 0, maxDelayMs: 0, deadlineMs: 1000 },
  });
  return { http, client, controller: TestBed.inject(HttpTestingController) };
}
const answer = (name: Parameters<typeof recorded>[0]) => {
  const { status, headers, body } = recorded(name);
  return [body, { status, statusText: String(status), headers }] as const;
};

describe('fetchThroughHttpClient', () => {
  it('passes status, headers and body through, for answers the client decodes', async () => {
    const { client, controller } = setUp();
    const sent = client.getAccounts();
    const request = controller.expectOne(`${API}/api/v1/accounts`);
    expect(request.request.method).toBe('GET');
    expect(request.request.headers.get('Accept')).toBe('application/json, application/problem+json');
    request.flush(DATA.accounts, { headers: { 'Content-Type': 'application/json' } });
    const result = await sent;
    expect(result.kind).toBe('ok');
    expect(result.kind === 'ok' && result.value.map((a) => a.accountNumber)).toEqual(['FF00ASHA0001', 'FF00ASHA0002']);
  });

  it('turns an error status into an answer, not an exception: the client sees the Problem Details', async () => {
    const { client, controller } = setUp();
    const sent = client.postTransfer({
      sourceAccountId: DATA.accounts[0]!.id, destinationAccountId: 'bbbbbbbb-0000-4000-8000-000000000001', amount: '25.00', currency: 'USD',
    }, '33506c05-8b3a-4c13-b1fa-480be1ad5296');
    const request = controller.expectOne(`${API}/api/v1/transfers`);
    expect(request.request.headers.get('Idempotency-Key')).toBe('33506c05-8b3a-4c13-b1fa-480be1ad5296');
    expect(JSON.parse(request.request.body as string)).toEqual(expect.objectContaining({ amount: '25.00', currency: 'USD' }));
    request.flush(...answer('transfer-key-reused-different-body'));
    const result = await sent;
    expect(result.kind === 'problem' && [result.status, result.problem.code]).toEqual([422, 'idempotency-key-reused']);
  });

  it('keeps response headers the client reads (Idempotent-Replayed)', async () => {
    const { client, controller } = setUp();
    const sent = client.postTransfer({
      sourceAccountId: DATA.accounts[0]!.id, destinationAccountId: 'bbbbbbbb-0000-4000-8000-000000000001', amount: '25.00', currency: 'USD',
    }, '33506c05-8b3a-4c13-b1fa-480be1ad5296');
    controller.expectOne(`${API}/api/v1/transfers`).flush(...answer('transfer-replayed'));
    const result = await sent;
    expect(result.kind === 'ok' && result.value.replayed).toBe(true);
  });

  it('cancels the HTTP request when the caller aborts', async () => {
    const { client, controller } = setUp();
    const abort = new AbortController();
    const sent = client.getAccounts({ signal: abort.signal });
    const request = controller.expectOne(`${API}/api/v1/accounts`);
    abort.abort();
    expect((await sent).kind).toBe('cancelled');
    expect(request.cancelled).toBe(true);
  });

  it('reports a failure without an HTTP answer as a network failure', async () => {
    const { client, controller } = setUp();
    const sent = client.getAccounts();
    controller.expectOne(`${API}/api/v1/accounts`).error(new ProgressEvent('error'));
    expect((await sent).kind).toBe('network');
  });
});

describe('Interceptors', () => {
  it('send the access token and a W3C traceparent to the API', () => {
    const { http, controller } = setUp();
    http.get(`${API}/api/v1/accounts`).subscribe();
    const { headers } = controller.expectOne(`${API}/api/v1/accounts`).request;
    expect(headers.get('Authorization')).toBe('Bearer simulated-token');
    expect(headers.get('traceparent')).toMatch(TRACEPARENT);
  });

  it('send neither the token nor the trace header to any other origin', () => {
    const { http, controller } = setUp();
    http.get('https://elsewhere.test/collect').subscribe();
    http.get('http://finflow.test.elsewhere.test/api/v1/accounts').subscribe();
    for (const url of ['https://elsewhere.test/collect', 'http://finflow.test.elsewhere.test/api/v1/accounts']) {
      const { headers } = controller.expectOne(url).request;
      expect(headers.has('Authorization')).toBe(false);
      expect(headers.has('traceparent')).toBe(false);
    }
  });

  it('send no token when nobody is signed in', () => {
    const { http, controller } = setUp(ANONYMOUS);
    http.get(`${API}/api/v1/accounts`).subscribe();
    expect(controller.expectOne(`${API}/api/v1/accounts`).request.headers.has('Authorization')).toBe(false);
  });

  it('start a new trace for every request', () => {
    const ids = new Set(Array.from({ length: 50 }, () => newTraceparent().slice(3, 35)));
    expect(ids.size).toBe(50);
  });

  it('end the session on a 401 from the API, and go to the signed-out page', async () => {
    const { http, controller } = setUp();
    http.get(`${API}/api/v1/accounts`).subscribe({ error: () => {} });
    controller.expectOne(`${API}/api/v1/accounts`).flush(...answer('accounts-unauthenticated'));
    expect(TestBed.inject(SessionStore).session().status).toBe('anonymous');
    await eventually(() => expect(TestBed.inject(Router).url).toBe('/signed-out'));
  });

  it('leave the session alone on a 401 from another origin, and on a 403 from the API', () => {
    const { http, controller } = setUp();
    http.get('https://elsewhere.test/x').subscribe({ error: () => {} });
    controller.expectOne('https://elsewhere.test/x').flush(null, { status: 401, statusText: 'Unauthorized' });
    http.get(`${API}/api/v1/accounts`).subscribe({ error: () => {} });
    controller.expectOne(`${API}/api/v1/accounts`).flush(null, { status: 403, statusText: 'Forbidden' });
    expect(TestBed.inject(SessionStore).session().status).toBe('signed-in');
  });
});
