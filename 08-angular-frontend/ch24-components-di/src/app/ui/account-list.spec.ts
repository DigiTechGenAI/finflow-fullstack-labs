import { ChangeDetectionStrategy, Component, input, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import type { Account } from '@finflow/client';
import { AccountList } from './account-list';
import { ASHA_EUR, recordedAccounts } from '../../testing/fakes';

/** Renders AccountList with inputs set through the component API. Note: no providers at all. */
async function render(accounts: ReadonlyArray<Account>, selectedId: string | null = null) {
  const fixture = TestBed.createComponent(AccountList);
  fixture.componentRef.setInput('accounts', accounts);
  fixture.componentRef.setInput('selectedId', selectedId);
  await fixture.whenStable();
  return { fixture, element: fixture.nativeElement as HTMLElement };
}

describe('AccountList (presentational)', () => {
  it('needs no providers: everything it shows comes through its inputs', async () => {
    const { element } = await render(recordedAccounts());
    expect([...element.querySelectorAll('h3')].map((h) => h.textContent)).toEqual(['USD account', 'EUR account']);
    expect([...element.querySelectorAll('.balance')].map((p) => p.textContent)).toEqual([
      'Available balance: $100.00', 'Available balance: €50.00',
    ]);
  });

  it('says which account is selected, and emits the one the user picks', async () => {
    const { fixture, element } = await render(recordedAccounts(), ASHA_EUR);
    expect([...element.querySelectorAll('button')].map((b) => b.getAttribute('aria-pressed'))).toEqual(['false', 'true']);
    const picked: string[] = [];
    fixture.componentInstance.accountSelected.subscribe((id) => picked.push(id));
    element.querySelector('button')?.click();
    expect(picked).toEqual(['aaaaaaaa-0000-4000-8000-000000000001']);
  });

  it('each button has a name that says which account it is for', async () => {
    const { element } = await render(recordedAccounts());
    expect([...element.querySelectorAll('button')].map((b) => b.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'Show activity for FF00ASHA0001', 'Show activity for FF00ASHA0002',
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
