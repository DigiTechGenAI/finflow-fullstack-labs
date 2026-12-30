// Chapter 26. The transfer page as a customer uses it: the whole app at /transfers/new, with a fake client.
import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { problemFromApi, transferFromApi, type Failure } from '@finflow/client';
import { App } from '../app';
import { API, ASHA_EUR, ASHA_USD, CUSTOMER, fakeClient, ok, provideFakeFinflow, provideHttpFinflow, recorded, timeout } from '../../testing/fakes';
import { eventually } from '../../testing/eventually';

const BEN = 'bbbbbbbb-0000-4000-8000-000000000001';

async function open(client = fakeClient()) {
  TestBed.configureTestingModule({ providers: [...provideFakeFinflow(client), provideLocationMocks()] });
  const fixture = TestBed.createComponent(App);
  TestBed.inject(Location).go('/transfers/new');
  TestBed.inject(Router).initialNavigation();
  const root = fixture.nativeElement as HTMLElement;
  await eventually(() => expect(root.querySelector('#transfer-from option[value="' + ASHA_USD + '"]')).not.toBeNull());
  const settle = () => fixture.whenStable();
  const field = (id: string) => root.querySelector<HTMLInputElement | HTMLSelectElement>(`#transfer-${id}`)!;
  const set = async (id: string, value: string) => {
    const element = field(id);
    element.value = value;
    element.dispatchEvent(new Event(element instanceof HTMLSelectElement ? 'change' : 'input'));
    element.dispatchEvent(new Event('blur'));
    await settle();
  };
  const click = async (name: string) => {
    const button = [...root.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(name));
    if (!button) throw new Error(`No button "${name}"`);
    button.click();
    await settle();
  };
  const text = (selector: string) => root.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
  const all = (selector: string) => [...root.querySelectorAll(selector)].map((e) => e.textContent?.replace(/\s+/g, ' ').trim());
  return { client, root, field, set, click, text, all, settle };
}

async function fillIn(page: Awaited<ReturnType<typeof open>>, amount = '25.5') {
  await page.set('from', ASHA_USD);
  await page.set('to', BEN);
  await page.set('amount', amount);
  await page.set('reference', 'Rent share');
}

describe('Transfer page', () => {
  it('lists the customer\'s accounts and saved payees, and no errors before a review is asked for', async () => {
    const page = await open();
    expect(page.all('#transfer-from option')).toEqual(['Choose an account', 'USD account FF00ASHA0001 ($100.00)', 'EUR account FF00ASHA0002 (€50.00)']);
    expect(page.all('#transfer-to option')).toEqual([
      'Choose an account or payee', 'Your USD account FF00ASHA0001', 'Your EUR account FF00ASHA0002', 'Ben, USD account FF00BENC0001',
    ]);
    expect(page.root.querySelector('.error-summary, .field-error')).toBeNull();
  });

  it('asking for a review of an empty form: an error summary that takes focus, and each field marked', async () => {
    const page = await open();
    await page.click('Review transfer');
    expect(page.all('.error-summary a')).toEqual(['Choose the account the money comes from.', 'Choose where the money goes.', 'Enter an amount.']);
    expect(document.activeElement?.id).toBe('error-summary-title');
    for (const id of ['from', 'to', 'amount']) {
      expect(page.field(id).getAttribute('aria-invalid')).toBe('true');
      expect(page.field(id).getAttribute('aria-describedby')).toContain(`transfer-${id}-error`);
    }
    expect(page.field('reference').getAttribute('aria-invalid')).toBe('false');
  });

  it('refuses an amount that is not plain decimal text', async () => {
    const page = await open();
    await fillIn(page, '1e3');
    await page.click('Review transfer');
    expect(page.text('#transfer-amount-error')).toBe('Error: Enter an amount such as 25 or 25.50, without commas or a currency sign.');
    expect(page.client.postTransfer).not.toHaveBeenCalled();
  });

  it('refuses a transfer to an account in another currency', async () => {
    const page = await open();
    await page.set('from', ASHA_USD);
    await page.set('to', ASHA_EUR);
    await page.set('amount', '5');
    await page.click('Review transfer');
    expect(page.text('#transfer-to-error')).toBe('Error: This account is in EUR; the money comes from a USD account. Choose a USD account.');
  });

  it('review, send, done: the exact amount is sent once, and the result takes focus', async () => {
    const page = await open();
    await fillIn(page);
    await page.click('Review transfer');
    expect(page.text('h2')).toBe('Check your transfer');
    expect(page.all('.summary-list dd')).toEqual(['USD account FF00ASHA0001', 'Ben, USD account FF00BENC0001', '$25.50', 'Rent share']);
    await page.click('Send $25.50');
    await eventually(() => expect(page.text('h2')).toBe('Transfer complete'));
    await page.settle();
    expect(document.activeElement?.textContent).toBe('Transfer complete');
    expect(page.client.postTransfer).toHaveBeenCalledTimes(1);
    expect(page.client.postTransfer.mock.calls[0]![0]).toEqual(expect.objectContaining({ amount: '25.50', currency: 'USD' }));
  });

  it('shows the API\'s answer on the field it is about, and keeps what the customer typed', async () => {
    const insufficient: Failure = {
      kind: 'problem', status: 422, attempts: 1, retryAfterSeconds: null,
      problem: problemFromApi({ type: 'https://finflow.example/problems/insufficient-funds', title: 'Business rule violated', status: 422 }),
    };
    const page = await open(fakeClient({ postTransfer: async () => insufficient }));
    await fillIn(page, '90');
    await page.click('Review transfer');
    await page.click('Send');
    await eventually(() => expect(page.text('#transfer-amount-error')).toBe('Error: There is not enough money in this account for this transfer.'));
    expect(page.field('amount').value).toBe('90');
    expect(page.field('amount').getAttribute('aria-invalid')).toBe('true');
    expect(page.all('.error-summary a')).toEqual(['There is not enough money in this account for this transfer.']);
  });

  it('an unclear outcome: "We don\'t know yet", then Check again with the same key finds it already made', async () => {
    const answers = [timeout, ok({ transfer: transferFromApi(recorded('transfer-replayed').body), replayed: true })];
    const page = await open(fakeClient({ postTransfer: async () => answers.shift()! }));
    await fillIn(page);
    await page.click('Review transfer');
    await page.click('Send');
    await eventually(() => expect(page.text('h2')).toBe("We don't know yet whether this transfer went through"));
    await page.click('Check again');
    await eventually(() => expect(page.text('h2')).toBe('This transfer was already made'));
    const keys = page.client.postTransfer.mock.calls.map((call) => call[1]);
    expect(keys).toHaveLength(2);
    expect(keys[1]).toBe(keys[0]);
  });

  it('Chapter 27: a reference that looks like HTML is shown as text, never run or parsed as markup', async () => {
    const page = await open();
    const hostile = '<img src=x onerror="globalThis.pwned=true">';
    await page.set('from', ASHA_USD);
    await page.set('to', BEN);
    await page.set('amount', '1');
    await page.set('reference', hostile);
    await page.click('Review transfer');
    const shown = [...page.root.querySelectorAll('dt')].find((dt) => dt.textContent === 'Reference')?.nextElementSibling;
    expect(shown?.textContent).toBe(hostile);
    expect(shown?.children).toHaveLength(0);
    expect(page.root.querySelector('img')).toBeNull();
    expect((globalThis as { pwned?: boolean }).pwned).toBeUndefined();
  });
});

describe('Transfer page: the session ends at Confirm (Chapter 27, scenario 8; real client and interceptors)', () => {
  it('one POST, a 401, no retry; the customer is told the transfer was not made', async () => {
    TestBed.configureTestingModule({ providers: [...provideHttpFinflow(CUSTOMER), provideLocationMocks()] });
    const fixture = TestBed.createComponent(App);
    TestBed.inject(Location).go('/transfers/new');
    TestBed.inject(Router).initialNavigation();
    const http = TestBed.inject(HttpTestingController);
    const reply = (url: string, name: Parameters<typeof recorded>[0]) =>
      eventually(() => http.expectOne(url).flush(JSON.stringify(recorded(name).body), { status: recorded(name).status, statusText: 'OK', headers: recorded(name).headers }));
    await reply(`${API}/api/v1/accounts`, 'accounts');
    await reply(`${API}/api/v1/transfer-policy`, 'transfer-policy');
    const root = fixture.nativeElement as HTMLElement;
    const from = (recorded('accounts').body as ReadonlyArray<{ id: string; currency: string }>).find((a) => a.currency === 'USD')!.id;
    await eventually(() => expect(root.querySelector(`#transfer-from option[value="${from}"]`)).not.toBeNull());

    const set = async (id: string, value: string) => {
      const element = root.querySelector<HTMLInputElement | HTMLSelectElement>(`#transfer-${id}`)!;
      element.value = value;
      element.dispatchEvent(new Event(element instanceof HTMLSelectElement ? 'change' : 'input'));
      await fixture.whenStable();
    };
    const click = async (name: string) => {
      [...root.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(name))!.click();
      await fixture.whenStable();
    };
    await set('from', from);
    await set('to', BEN);
    await set('amount', '2.50');
    await click('Review transfer');
    // Not click(): whenStable() would wait for the POST, which only the test can answer.
    [...root.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Send $2.50')!.click();

    const unauthorized = recorded('accounts-unauthenticated');
    await eventually(() => http.expectOne({ method: 'POST', url: `${API}/api/v1/transfers` })
      .flush(JSON.stringify(unauthorized.body), { status: 401, statusText: 'Unauthorized', headers: unauthorized.headers }));
    await eventually(() => expect(TestBed.inject(Location).path()).toBe('/signed-out'));
    await fixture.whenStable();
    expect(http.match({ method: 'POST', url: `${API}/api/v1/transfers` })).toHaveLength(0);   // not sent again
    expect(root.querySelector('[data-testid="session-ended"]')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Your session ended. FinFlow did not carry out the request that found this out, so if you were confirming a transfer, it was not made and no money was moved.');
  });
});

