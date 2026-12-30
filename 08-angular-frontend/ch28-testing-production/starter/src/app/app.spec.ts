import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideLocationMocks } from '@angular/common/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import type { Account, FinflowClient, Result, StatementPage } from '@finflow/client';
import { App } from './app';
import type { Session } from './core/session';
import {
  ADMIN, ANONYMOUS, ASHA_EUR, ASHA_USD, CUSTOMER, TELLER,
  API, fakeClient, later, ok, provideFakeFinflow, provideHttpFinflow, recorded, recordedAccounts, timeout,
} from '../testing/fakes';
import { eventually } from '../testing/eventually';

/** The whole app (shell, router, real routes) at `url`, with a fake client and the given session. */
async function renderAt(url: string, client = fakeClient(), session: Session = CUSTOMER) {
  // Location mocks: an in-memory address bar and history, with a back() that behaves like the browser's.
  TestBed.configureTestingModule({ providers: [...provideFakeFinflow(client, session), provideLocationMocks()] });
  const fixture = TestBed.createComponent(App);
  const router = TestBed.inject(Router);
  // As in a browser: the address is there first, then the app starts, reads it, and listens for Back/Forward.
  TestBed.inject(Location).go(url);
  router.initialNavigation();
  await eventually(() => expect(router.navigated).toBe(true));
  await fixture.whenStable();
  /** What the address bar shows. With skipLocationChange it differs from router.url, the router's own state. */
  const address = () => TestBed.inject(Location).path();
  return { client, fixture, router, address, root: fixture.nativeElement as HTMLElement };
}
const text = (root: Element, selector: string) => root.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
const navLinks = (root: Element) =>
  [...root.querySelectorAll('nav a')].map((a) => `${a.textContent?.trim()}${a.getAttribute('aria-current') ? ` [${a.getAttribute('aria-current')}]` : ''}`);

describe('App shell', () => {
  it('has the landmarks of Chapter 1, with a skip link to the main content', async () => {
    const { root } = await renderAt('/');
    expect([...root.querySelectorAll('header, nav, main, footer')].map((e) => e.localName)).toEqual(['header', 'nav', 'main', 'footer']);
    expect(root.querySelector('a.skip-link')?.getAttribute('href')).toBe('#main');
    expect(root.querySelector('main')?.id).toBe('main');
  });

  it('shows each role only its own links', async () => {
    expect(navLinks((await renderAt('/', fakeClient(), CUSTOMER)).root)).toEqual(['Accounts [true]', 'Move money']);
    TestBed.resetTestingModule();
    expect(navLinks((await renderAt('/teller', fakeClient(), TELLER)).root)).toEqual(['Teller desk [true]']);
    TestBed.resetTestingModule();
    expect(navLinks((await renderAt('/admin', fakeClient(), ADMIN)).root)).toEqual(['Administration [true]']);
    TestBed.resetTestingModule();
    const anonymous = await renderAt('/signed-out', fakeClient(), ANONYMOUS);
    expect(navLinks(anonymous.root)).toEqual([]);
    expect(text(anonymous.root, 'header .summary')).toBe('Signed out');
  });
});

describe('Routes', () => {
  it('/ goes to the accounts, titled, and the accounts are requested once for header and page', async () => {
    const { client, router, root } = await renderAt('/');
    expect(router.url).toBe('/accounts');
    expect(document.title).toBe('Your accounts · FinFlow');
    expect(client.getAccounts).toHaveBeenCalledTimes(1);
    expect(text(root, 'header .summary')).toBe('Signed in as Asha · 2 accounts');
    expect([...root.querySelectorAll('ff-account-list h3')].map((h) => h.textContent)).toEqual(['USD account', 'EUR account']);
  });

  it('a deep link opens that account: title, statement, and the account link marked as the current page', async () => {
    const { root } = await renderAt(`/accounts/${ASHA_USD}`);
    expect(document.title).toBe('Activity, USD account FF00ASHA0001 · FinFlow');
    expect(root.querySelectorAll('tbody tr')).toHaveLength(5);
    expect([...root.querySelectorAll('ff-account-list a')].map((a) => a.getAttribute('aria-current'))).toEqual(['page', null]);
    expect(navLinks(root)).toEqual(['Accounts [true]', 'Move money']);
  });

  it('following a link changes the address, the title and the statement, and moves focus to the new heading', async () => {
    const { client, fixture, address, root } = await renderAt(`/accounts/${ASHA_USD}`);
    expect(document.activeElement).toBe(document.body);              // a page load keeps the browser's focus
    (root.querySelectorAll<HTMLAnchorElement>('ff-account-list a')[1])?.click();
    await eventually(() => expect(address()).toBe(`/accounts/${ASHA_EUR}`));
    await fixture.whenStable();
    expect(document.title).toBe('Activity, EUR account FF00ASHA0002 · FinFlow');
    expect(text(root, '[aria-labelledby="activity-heading"] p')).toBe('No activity on FF00ASHA0002 yet.');
    expect(document.activeElement?.id).toBe('activity-heading');
    expect(client.getStatementPage.mock.calls.map(([id]) => id)).toEqual([ASHA_USD, ASHA_EUR]);
  });

  it('Back returns to the previous account', async () => {
    const { fixture, router, root } = await renderAt(`/accounts/${ASHA_USD}`);
    await router.navigateByUrl(`/accounts/${ASHA_EUR}`);
    await fixture.whenStable();
    TestBed.inject(Location).back();
    await eventually(() => expect(router.url).toBe(`/accounts/${ASHA_USD}`));
    await fixture.whenStable();
    expect(root.querySelectorAll('tbody tr')).toHaveLength(5);
    expect(document.title).toBe('Activity, USD account FF00ASHA0001 · FinFlow');
  });

  it('an address that cannot be an account id shows "not found", keeps the address, and asks the API nothing', async () => {
    const { client, address, root } = await renderAt('/accounts/12345');
    expect(text(root, 'h1')).toBe('Page not found');
    expect(address()).toBe('/accounts/12345');
    expect(document.title).toBe('Page not found · FinFlow');
    expect(client.getAccounts).not.toHaveBeenCalled();
    expect(client.getStatementPage).not.toHaveBeenCalled();
  });

  it('an account id that is not one of yours shows "not found" and loads no statement', async () => {
    const { client, address, root } = await renderAt('/accounts/bbbbbbbb-0000-4000-8000-000000000009');
    expect(text(root, 'h1')).toBe('Page not found');
    expect(address()).toBe('/accounts/bbbbbbbb-0000-4000-8000-000000000009');
    expect(client.getStatementPage).not.toHaveBeenCalled();
  });

  it('an unknown address shows "not found"', async () => {
    const { root } = await renderAt('/no/such/page');
    expect(text(root, 'h1')).toBe('Page not found');
  });

  it('a customer who types /teller sees "not available", and the address stays', async () => {
    const { address, root } = await renderAt('/teller');
    expect(text(root, 'h1')).toBe('This page is not available to you');
    expect(address()).toBe('/teller');
  });

  it('a teller reaches the teller desk, and not the customer pages', async () => {
    const teller = await renderAt('/teller', fakeClient(), TELLER);
    expect(text(teller.root, 'h1')).toBe('Teller desk');
    expect(document.title).toBe('Teller desk · FinFlow');
    await teller.router.navigateByUrl('/accounts');
    await teller.fixture.whenStable();
    expect(text(teller.root, 'h1')).toBe('This page is not available to you');
    expect(teller.client.getAccounts).not.toHaveBeenCalled();
  });

  it('without a session, every protected page goes to "signed out"', async () => {
    const { router, root } = await renderAt(`/accounts/${ASHA_USD}`, fakeClient(), ANONYMOUS);
    expect(router.url).toBe('/signed-out');
    expect(text(root, 'h1')).toBe('You are signed out');
  });

  it('a 401 from the API ends the session: "signed out", no account links left (real client, interceptors)', async () => {
    TestBed.configureTestingModule({ providers: [...provideHttpFinflow(CUSTOMER), provideLocationMocks()] });
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    TestBed.inject(Location).go('/accounts');
    router.initialNavigation();
    const http = TestBed.inject(HttpTestingController);
    const unauthorized = recorded('accounts-unauthenticated');
    await eventually(() => http.expectOne(`${API}/api/v1/accounts`)
      .flush(unauthorized.body, { status: 401, statusText: 'Unauthorized', headers: unauthorized.headers }));
    await eventually(() => expect(TestBed.inject(Location).path()).toBe('/signed-out'));
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    expect(text(root, 'h1')).toBe('You are signed out');
    expect(text(root, 'header .summary')).toBe('Signed out');
    expect(navLinks(root)).toEqual([]);
    expect(text(root, 'main button')).toBe('Sign in');
  });

  it('a failed load is explained on the accounts page', async () => {
    const { root } = await renderAt('/accounts', fakeClient({ getAccounts: async () => timeout }));
    expect(text(root, '[role="alert"]')).toBe('Loading your accounts took too long. Check your connection and try again.');
    expect(text(root, 'header .summary')).toBe('Signed in as Asha');
  });

  it('a deep link while the API is failing keeps the address and explains the failure', async () => {
    const { address, root } = await renderAt(`/accounts/${ASHA_USD}`, fakeClient({ getAccounts: async () => timeout }));
    expect(address()).toBe(`/accounts/${ASHA_USD}`);
    expect(text(root, '[role="alert"]')).toMatch(/^Loading your accounts took too long/);
  });

  it('lists every account once they arrive, after the screen has rendered (as on a real network)', async () => {
    const answer = later<Result<ReadonlyArray<Account>>>();
    TestBed.configureTestingModule({ providers: provideFakeFinflow(fakeClient({ getAccounts: () => answer.promise })) });
    const fixture = TestBed.createComponent(App);
    fixture.autoDetectChanges();
    void TestBed.inject(Router).navigateByUrl('/accounts');
    const root = fixture.nativeElement as HTMLElement;
    await eventually(() => expect(text(root, '[role="status"]')).toBe('Loading your accounts…'));
    answer.resolve(ok(recordedAccounts()));
    await fixture.whenStable();
    expect([...root.querySelectorAll('ff-account-list h3')].map((h) => h.textContent)).toEqual(['USD account', 'EUR account']);
    expect([...root.querySelectorAll('.totals dt')].map((dt) => dt.textContent)).toEqual(['Total EUR', 'Total USD']);
  });

  it('leaving an account aborts its statement load', async () => {
    const signals: Array<AbortSignal | undefined> = [];
    const client = fakeClient({
      getStatementPage: (_id, options) => { signals.push(options?.signal); return later<Result<StatementPage>>().promise; },
    } satisfies Partial<FinflowClient>);
    TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
    const fixture = TestBed.createComponent(App);
    fixture.autoDetectChanges();
    const router = TestBed.inject(Router);
    void router.navigateByUrl(`/accounts/${ASHA_USD}`);
    await eventually(() => expect(signals).toHaveLength(1));
    await router.navigateByUrl('/transfers/new');
    expect(signals[0]?.aborted).toBe(true);
  });
});
