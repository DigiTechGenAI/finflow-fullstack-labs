import { ChangeDetectionStrategy, Component, input, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import type { Account } from '@finflow/client';
import { AccountList } from './account-list';
import { provideRouter } from '@angular/router';
import { ASHA_EUR, ASHA_USD, recordedAccounts } from '../../testing/fakes';

/**
 * Renders AccountList with inputs set through the component API. Its links need a Router, so the test provides
 * one with no routes; no app service is provided.
 */
async function render(accounts: ReadonlyArray<Account>) {
  TestBed.configureTestingModule({ providers: [provideRouter([])] });
  const fixture = TestBed.createComponent(AccountList);
  fixture.componentRef.setInput('accounts', accounts);
  await fixture.whenStable();
  return { fixture, element: fixture.nativeElement as HTMLElement };
}

describe('AccountList (presentational)', () => {
  it('needs no app services: everything it shows comes through its inputs', async () => {
    const { element } = await render(recordedAccounts());
    expect([...element.querySelectorAll('h3')].map((h) => h.textContent)).toEqual(['USD account', 'EUR account']);
    expect([...element.querySelectorAll('.balance')].map((p) => p.textContent)).toEqual([
      'Available balance: $100.00', 'Available balance: €50.00',
    ]);
  });

  it('links each account to its own address, with a name that says which account it is for', async () => {
    const { element } = await render(recordedAccounts());
    expect([...element.querySelectorAll('a')].map((a) => [a.getAttribute('href'), a.textContent?.replace(/\s+/g, ' ').trim()]))
      .toEqual([
        [`/accounts/${ASHA_USD}`, 'Show activity for FF00ASHA0001'],
        [`/accounts/${ASHA_EUR}`, 'Show activity for FF00ASHA0002'],
      ]);
  });

  it('shows the status of an account that is not active', async () => {
    const [usd] = recordedAccounts();
    const frozen = { ...usd!, status: 'FROZEN' } as Account;
    const { element } = await render([frozen]);
    expect(element.textContent).toContain('Status: frozen');
  });

  it('says so when there are no accounts', async () => {
    const { element } = await render([]);
    expect(element.textContent?.trim()).toBe('You have no accounts yet.');
  });
});

@Component({
  imports: [AccountList],
  template: `<ff-account-list [accounts]="accounts()" />`,
})
class Host {
  readonly accounts = signal<Account[]>([]);
}

describe('OnPush, the default in Angular 22', () => {
  it('a change inside an array the view already has is not seen; a new array is', async () => {
    const [usd, eur] = recordedAccounts();
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.accounts.set([usd!]);
    await fixture.whenStable();
    const count = () => (fixture.nativeElement as HTMLElement).querySelectorAll('h3').length;
    expect(count()).toBe(1);

    fixture.componentInstance.accounts().push(eur!);        // same array: the signal does not change
    fixture.detectChanges();
    await fixture.whenStable();
    expect(count()).toBe(1);

    fixture.componentInstance.accounts.update((list) => [...list]);   // a new array: the signal changes
    await fixture.whenStable();
    expect(count()).toBe(2);
  });
});

// The control for the test above: the same child written twice, once with no changeDetection setting (the
// default) and once with Eager, the strategy Angular 22 calls "check whenever the traversal reaches it". The
// parent changes a field of an object it already passed in: same object, so no input changes.
type Box = { count: number };

@Component({ selector: 'ff-default-child', template: `{{ box().count }}` })
class DefaultChild { readonly box = input.required<Box>(); }

@Component({ selector: 'ff-eager-child', changeDetection: ChangeDetectionStrategy.Eager, template: `{{ box().count }}` })
class EagerChild { readonly box = input.required<Box>(); }

@Component({
  imports: [DefaultChild, EagerChild],
  changeDetection: ChangeDetectionStrategy.Eager,
  template: `<ff-default-child [box]="box" /> <ff-eager-child [box]="box" />`,
})
class Parent { readonly box: Box = { count: 1 }; }

describe('the default change detection strategy', () => {
  it('is OnPush: after an in-place change, only the Eager child shows it', async () => {
    const fixture = TestBed.createComponent(Parent);
    await fixture.whenStable();
    const shown = () => {
      const element = fixture.nativeElement as HTMLElement;
      return [element.querySelector('ff-default-child')?.textContent, element.querySelector('ff-eager-child')?.textContent];
    };
    expect(shown()).toEqual(['1', '1']);
    fixture.componentInstance.box.count = 2;
    // Zoneless: a pass refreshes only views marked dirty (an event, a signal change, markForCheck). Mark the
    // parent, as a click on it would. detectChanges(false) skips development mode's second pass, which reported
    // NG0100 for the Eager child when the parent was not marked (it had not been refreshed in the first pass).
    fixture.componentRef.changeDetectorRef.markForCheck();
    fixture.detectChanges(false);
    expect(shown()).toEqual(['1', '2']);
  });

});
