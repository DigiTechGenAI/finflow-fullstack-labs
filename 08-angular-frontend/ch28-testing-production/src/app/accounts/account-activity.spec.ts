import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { RouterTestingHarness } from '@angular/router/testing';
import { AccountActivity } from './account-activity';
import { ASHA_EUR, ASHA_USD, fakeClient, ok, provideFakeFinflow, statementPage, type FakeClient } from '../../testing/fakes';
import { eventually } from '../../testing/eventually';

async function harness(client: FakeClient = fakeClient()) {
  TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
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

/** Three pages for Asha's USD account: 20, 20 and 5 entries. */
const paged = () => fakeClient({
  getStatementPage: async (_id, options) => ok(
    options?.cursor === undefined ? statementPage(0, 20, 'c-20')
      : options.cursor === 'c-20' ? statementPage(20, 20, 'c-40') : statementPage(40, 5, null)),
});

describe('AccountActivity: the history table (Chapter 27)', () => {
  const moreButton = (root: HTMLElement) =>
    [...root.querySelectorAll('button')].find((b) => /older activity/.test(b.textContent ?? '')) ?? null;

  it('is a real table: a caption, a header cell with scope for every column, amounts end-aligned', async () => {
    const { open } = await harness(paged());
    const { root } = await open(`/accounts/${ASHA_USD}`);
    const table = root.querySelector('table');
    expect(table?.querySelector('caption')?.textContent?.trim()).toBe('Recent activity, all entries, newest first');
    expect([...(table?.querySelectorAll('thead th') ?? [])].map((th) => th.getAttribute('scope'))).toEqual(['col', 'col', 'col', 'col']);
    const firstRow = table?.querySelector('tbody tr');
    expect([...(firstRow?.children ?? [])].map((td) => td.classList.contains('numeric'))).toEqual([false, false, true, true]);
  });

  it('Load older activity adds a page, says so once, and keeps the newest-first order', async () => {
    const { h, open } = await harness(paged());
    const { root } = await open(`/accounts/${ASHA_USD}`);
    const status = () => root.querySelector('[data-testid="history-status"]');
    expect(status()?.getAttribute('role')).toBe('status');
    expect(status()?.textContent?.trim()).toBe('');

    moreButton(root)?.click();
    await eventually(async () => {
      await h.fixture.whenStable();
      expect(root.querySelectorAll('tbody tr')).toHaveLength(40);
    });
    expect(status()?.textContent?.trim()).toBe('20 older entries loaded, 40 in all.');
    // One live region for the list, not one per row.
    expect(root.querySelectorAll('[role="status"], [aria-live]')).toHaveLength(1);
    const dates = [...root.querySelectorAll('tbody tr td:first-child')].map((td) => td.textContent ?? '');
    expect(dates).toEqual(dates.toSorted().reverse());
  });

  it('while a page loads, the button keeps focus and says so, and the table is marked busy', async () => {
    let release = (): void => undefined;
    const client = fakeClient({
      getStatementPage: (_id, options) => options?.cursor === undefined
        ? Promise.resolve(ok(statementPage(0, 20, 'c-20')))
        : new Promise((resolve) => { release = () => resolve(ok(statementPage(20, 20, 'c-40'))); }),
    });
    const { h, open } = await harness(client);
    const { root } = await open(`/accounts/${ASHA_USD}`);
    const button = moreButton(root);
    button?.focus();
    button?.click();
    h.fixture.detectChanges();
    expect(moreButton(root)).toBe(button);
    expect(button?.getAttribute('aria-disabled')).toBe('true');
    expect(button?.textContent?.trim()).toBe('Loading older activity…');
    expect(root.querySelector('.table-scroll')?.getAttribute('aria-busy')).toBe('true');
    expect(document.activeElement).toBe(button);
    release();
    await eventually(async () => {
      await h.fixture.whenStable();
      expect(root.querySelector('.table-scroll')?.getAttribute('aria-busy')).toBe('false');
    });
    expect(document.activeElement).toBe(button);
  });

  it('after the last page, the button gives way to a sentence, and focus moves to it', async () => {
    const { h, open } = await harness(paged());
    const { root } = await open(`/accounts/${ASHA_USD}`);
    for (const expected of [40, 45]) {
      const button = moreButton(root);
      button?.focus();
      button?.click();
      await eventually(async () => {
        await h.fixture.whenStable();
        expect(root.querySelectorAll('tbody tr')).toHaveLength(expected);
      });
    }
    await eventually(() => expect(document.activeElement?.textContent?.trim()).toBe('All 45 entries are shown.'));
    expect(moreButton(root)).toBeNull();
    expect(root.querySelector('[data-testid="history-status"]')?.textContent?.trim())
      .toBe('5 older entries loaded, 45 in all. That is all of them.');
  });
});
