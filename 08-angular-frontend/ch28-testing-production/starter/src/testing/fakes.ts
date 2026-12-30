// Test support (not part of the app build). A FinflowClient that answers from the responses recorded from the
// Chapter 20 API (tests/fixtures), decoded by the same Chapter 23 functions the real client uses. No network.
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { type EnvironmentProviders, type Provider } from '@angular/core';
import {
  accountsFromApi, pageFromApi, policyFromApi, problemFromApi, transferFromApi,
  type Failure, type FinflowClient, type Result, type StatementPage,
} from '@finflow/client';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from '../app/app.routes';
import { FINFLOW_CLIENT, provideFinflow } from '../app/core/finflow';
import { FINFLOW_INTERCEPTORS } from '../app/core/http';
import { FinflowTitleStrategy } from '../app/core/navigation';
import { AUTH } from '../app/core/auth';
import { SimulatedAuth } from '../app/core/simulated-auth';
import { SESSION, type Session } from '../app/core/session';
import DATA from '../../../tests/fixtures/mock-data.json';
import RECORDED from '../../../tests/fixtures/chapter20-responses.json';

export const ASHA_USD = 'aaaaaaaa-0000-4000-8000-000000000001';
export const ASHA_EUR = 'aaaaaaaa-0000-4000-8000-000000000002';
export const recordedAccounts = () => accountsFromApi(DATA.accounts);

export const ok = <T>(value: T): Result<T> => ({ kind: 'ok', status: 200, value, attempts: 1 });
export const timeout: Failure = { kind: 'timeout', attempts: 3 };
export const unauthenticated: Failure = {
  kind: 'problem', status: 401, attempts: 1, retryAfterSeconds: null,
  problem: problemFromApi(RECORDED['accounts-unauthenticated'].body),
};
/** A recorded Problem Details body, as the API sends it. */
export const recorded = (name: keyof typeof RECORDED) => RECORDED[name];
export const riskCheckDown: Failure = {
  kind: 'problem', status: 503, attempts: 3, retryAfterSeconds: 5,
  problem: problemFromApi(RECORDED['transfer-risk-check-unavailable'].body),
};

const history = (accountId: string): unknown =>
  ({ items: (DATA.transactions as Record<string, unknown[]>)[accountId] ?? [], nextCursor: null });

export type FakeClient = FinflowClient & {
  readonly getAccounts: ReturnType<typeof vi.fn<FinflowClient['getAccounts']>>;
  readonly getStatementPage: ReturnType<typeof vi.fn<FinflowClient['getStatementPage']>>;
  readonly postTransfer: ReturnType<typeof vi.fn<FinflowClient['postTransfer']>>;
};

/** A fake client with recorded answers; pass replacements for any method. */
export function fakeClient(overrides: Partial<Pick<FinflowClient, 'getAccounts' | 'getStatementPage' | 'postTransfer'>> = {}): FakeClient {
  return {
    getAccounts: vi.fn<FinflowClient['getAccounts']>(overrides.getAccounts ?? (async () => ok(recordedAccounts()))),
    getStatementPage: vi.fn<FinflowClient['getStatementPage']>(overrides.getStatementPage
      ?? (async (accountId) => ok(pageFromApi(history(accountId))))),
    getTransferPolicy: async () => ok(policyFromApi(RECORDED['transfer-policy'].body)),
    postTransfer: vi.fn<FinflowClient['postTransfer']>(overrides.postTransfer
      ?? (async () => ok({ transfer: transferFromApi(RECORDED['transfer-created'].body), replayed: false }))),
  };
}

export const CUSTOMER: Session = { status: 'signed-in', subject: 'asha', name: 'Asha', roles: ['CUSTOMER'] };
export const TELLER: Session = { status: 'signed-in', subject: 'tomas', name: 'Tomás', roles: ['TELLER'] };
export const ADMIN: Session = { status: 'signed-in', subject: 'ada', name: 'Ada', roles: ['ADMIN'] };
export const ANONYMOUS: Session = { status: 'anonymous' };

export const API = 'http://finflow.test';

/** Providers for TestBed: the app's configuration, routes and session, and a fake in place of the real client. */
export function provideFakeFinflow(client: FinflowClient, session: Session = CUSTOMER): Array<Provider | EnvironmentProviders> {
  return [...appProviders(session), { provide: FINFLOW_CLIENT, useValue: client }];
}

/**
 * Providers for TestBed with the *real* client: HttpClient with the app's interceptors, answered by
 * HttpTestingController. The test sees every request as it leaves the app, headers included.
 */
export function provideHttpFinflow(session: Session = CUSTOMER): Array<Provider | EnvironmentProviders> {
  return [
    ...appProviders(session),
    provideHttpClient(withInterceptors(FINFLOW_INTERCEPTORS)),
    provideHttpClientTesting(),
  ];
}

function appProviders(session: Session): Array<Provider | EnvironmentProviders> {
  return [
    provideFinflow({ apiBaseUrl: API, timeZone: 'America/New_York' }),
    { provide: SESSION, useValue: session },
    { provide: AUTH, useClass: SimulatedAuth },
    provideRouter(routes, withComponentInputBinding()),
    { provide: TitleStrategy, useClass: FinflowTitleStrategy },
  ];
}

/** A promise you resolve later: lets a test decide when "the server" answers. */
export const later = <T>() => Promise.withResolvers<T>();

/** A page in the API's own JSON shape, decoded by the client: `count` debits of 1.00 USD, ids from `first`. */
export function statementPage(first: number, count: number, nextCursor: string | null, accountId = ASHA_USD): StatementPage {
  return pageFromApi({
    items: Array.from({ length: count }, (_, i) => ({
      entryId: `e2000000-0000-4000-8000-${String(first + i).padStart(12, '0')}`,
      transferId: `72000000-0000-4000-8000-${String(first + i).padStart(12, '0')}`,
      direction: 'DEBIT', amount: '1.00', currency: accountId === ASHA_USD ? 'USD' : 'EUR',
      createdAt: new Date(Date.UTC(2026, 11, 15) - (first + i) * 3_600_000).toISOString(),
      counterpartyAccountId: 'bbbbbbbb-0000-4000-8000-000000000001',
    })),
    nextCursor,
  });
}
