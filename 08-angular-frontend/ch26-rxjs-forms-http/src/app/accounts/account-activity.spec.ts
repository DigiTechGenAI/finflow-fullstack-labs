import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { RouterTestingHarness } from '@angular/router/testing';
import { AccountActivity } from './account-activity';
import { ASHA_EUR, ASHA_USD, fakeClient, provideFakeFinflow } from '../../testing/fakes';

async function harness() {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(fakeClient()) });
  const h = await RouterTestingHarness.create();
  /** Navigates and returns the AccountActivity inside the accounts layout (the harness returns the top route's). */
  const open = async (url: string) => {
    await h.navigateByUrl(url);
    await h.fixture.whenStable();
    const found = h.fixture.debugElement.query(By.directive(AccountActivity));
    return { component: found.componentInstance as AccountActivity, root: found.nativeElement as HTMLElement };
  };
  return { h, open };
}
const rows = (root: Element | null) => [...(root?.querySelectorAll('tbody tr') ?? [])].map((tr) => tr.children[1]?.textContent);

describe('AccountActivity (routed container)', () => {
  it('moving between accounts keeps the same component and changes its input', async () => {
    const { open } = await harness();
    const first = await open(`/accounts/${ASHA_USD}`);
    const second = await open(`/accounts/${ASHA_EUR}`);
    expect(second.component).toBe(first.component);
    expect(second.root.querySelector('h2')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Recent activity, EUR account FF00ASHA0002');
  });

  it('the filter shows money in or out, and goes back to "all" when the account changes', async () => {
    const { h, open } = await harness();
    const { root } = await open(`/accounts/${ASHA_USD}`);
    expect(rows(root)).toEqual(['Money out', 'Money in', 'Money in', 'Money out', 'Money in']);

    root?.querySelector<HTMLInputElement>('input[value="in"]')?.click();
    await h.fixture.whenStable();
    expect(rows(root)).toEqual(['Money in', 'Money in', 'Money in']);
    expect(root?.querySelector('caption')?.textContent).toBe('Recent activity, money in only, newest first');

    await open(`/accounts/${ASHA_EUR}`);
    const back = await open(`/accounts/${ASHA_USD}`);
    expect(rows(back.root)).toHaveLength(5);
    expect(back.root.querySelector<HTMLInputElement>('input[value="all"]')?.checked).toBe(true);
  });

  it('the balance after each entry is the account\'s, whatever the filter hides', async () => {
    const { h, open } = await harness();
    const { root } = await open(`/accounts/${ASHA_USD}`);
    root.querySelector<HTMLInputElement>('input[value="out"]')?.click();
    await h.fixture.whenStable();
    const balances = [...root.querySelectorAll('tbody tr')].map((tr) => tr.children[3]?.textContent);
    expect(balances).toEqual(['$100.00', '$0.00']);
  });
});
