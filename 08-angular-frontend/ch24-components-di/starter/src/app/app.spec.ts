import { TestBed } from '@angular/core/testing';
import type { Account, Result, StatementPage } from '@finflow/client';
import { App } from './app';
import { ASHA_EUR, ASHA_USD, fakeClient, later, ok, provideFakeFinflow, recordedAccounts, timeout } from '../testing/fakes';

async function renderApp(client = fakeClient()) {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
  const fixture = TestBed.createComponent(App);
  await fixture.whenStable();
  return { client, fixture, root: fixture.nativeElement as HTMLElement };
}
const text = (root: HTMLElement, selector: string) => root.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();

describe('App: the accounts screen', () => {
  it('has the landmarks of Chapter 1, with a skip link to the main content', async () => {
    const { root } = await renderApp();
    expect([...root.querySelectorAll('header, nav, main, footer')].map((e) => e.localName)).toEqual(['header', 'nav', 'main', 'footer']);
    expect(root.querySelector('a.skip-link')?.getAttribute('href')).toBe('#main');
    expect(root.querySelector('main')?.id).toBe('main');
    expect(root.querySelector('nav')?.getAttribute('aria-label')).toBe('Main');
  });

  it('lists every account once they arrive, after the screen has rendered (as on a real network)', async () => {
    const answer = later<Result<ReadonlyArray<Account>>>();
    TestBed.configureTestingModule({ providers: provideFakeFinflow(fakeClient({ getAccounts: () => answer.promise })) });
    const fixture = TestBed.createComponent(App);
    fixture.autoDetectChanges();
    const root = fixture.nativeElement as HTMLElement;
    await vi.waitFor(() => expect(text(root, '[role="status"]')).toBe('Loading your accounts…'));
    answer.resolve(ok(recordedAccounts()));
    await fixture.whenStable();
    expect([...root.querySelectorAll('ff-account-list h3')].map((h) => h.textContent)).toEqual(['USD account', 'EUR account']);
    expect([...root.querySelectorAll('.totals dt')].map((dt) => dt.textContent)).toEqual(['Total EUR', 'Total USD']);
  });

  it('the header and the page share one AccountsStore: the accounts are requested once', async () => {
    const { client, root } = await renderApp();
    expect(client.getAccounts).toHaveBeenCalledTimes(1);
    expect(text(root, 'header .summary')).toBe('Signed in as Asha · 2 accounts');
    expect([...root.querySelectorAll('.totals > div')].map((d) => `${text(d as HTMLElement, 'dt')}: ${text(d as HTMLElement, 'dd')}`))
      .toEqual(['Total EUR: €50.00', 'Total USD: $100.00']);
  });

  it('shows the first account\'s activity, and another account\'s when the user picks it', async () => {
    const { client, fixture, root } = await renderApp();
    expect(root.querySelectorAll('tbody tr')).toHaveLength(5);
    root.querySelectorAll('button')[1]?.click();
    await fixture.whenStable();
    expect(text(root, '[aria-labelledby="activity-heading"] p')).toBe('No activity on FF00ASHA0002 yet.');
    expect(client.getStatementPage.mock.calls.map(([id]) => id)).toEqual([ASHA_USD, ASHA_EUR]);
  });

  // A server that never answers; like the real client, the fake reports 'cancelled' once its signal is aborted.
  // These tests wait for the request itself: whenStable() would wait for the load, which never ends on its own.
  function slowStatements() {
    const signals: AbortSignal[] = [];
    const client = fakeClient({
      getStatementPage: (_id, options) => {
        const signal = options?.signal ?? AbortSignal.abort();
        signals.push(signal);
        const answer = later<Result<StatementPage>>();
        signal.addEventListener('abort', () => answer.resolve({ kind: 'cancelled', attempts: 1 }), { once: true });
        return answer.promise;
      },
    });
    TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
    const fixture = TestBed.createComponent(App);
    fixture.autoDetectChanges();
    return { signals, fixture, root: fixture.nativeElement as HTMLElement };
  }

  it('switching accounts while a load is in flight aborts it (latest wins)', async () => {
    const { signals, root } = slowStatements();
    await vi.waitFor(() => expect(signals).toHaveLength(1));
    root.querySelectorAll('button')[1]?.click();
    await vi.waitFor(() => expect(signals).toHaveLength(2));
    expect(signals.map((s) => s.aborted)).toEqual([true, false]);
  });

  it('leaving the screen aborts the load still in flight', async () => {
    const { signals, fixture } = slowStatements();
    await vi.waitFor(() => expect(signals).toHaveLength(1));
    expect(signals[0]?.aborted).toBe(false);
    fixture.destroy();
    expect(signals[0]?.aborted).toBe(true);
  });

  it('a failed load is explained, and the header shows no count', async () => {
    const { root } = await renderApp(fakeClient({ getAccounts: async () => timeout }));
    expect(text(root, '[role="alert"]')).toBe('Loading your accounts took too long. Check your connection and try again.');
    expect(root.querySelector('header .summary')).toBeNull();
  });
});
