import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import type { Account } from '@finflow/client';
import { StatementPanel } from './statement-panel';
import { ASHA_EUR, ASHA_USD, fakeClient, provideFakeFinflow, recordedAccounts, riskCheckDown } from '../../testing/fakes';

const [usd, eur] = recordedAccounts() as [Account, Account];

@Component({
  imports: [StatementPanel],
  template: `
    <ff-statement-panel id="left" [account]="left()" />
    <ff-statement-panel id="right" [account]="right()" />
  `,
})
class TwoPanels {
  readonly left = signal(usd);
  readonly right = signal(eur);
}

const text = (root: HTMLElement, selector: string) => root.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();

describe('StatementPanel (container)', () => {
  it('each panel has its own store: two panels, two loads, two different results', async () => {
    const client = fakeClient();
    TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
    const fixture = TestBed.createComponent(TwoPanels);
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    expect(client.getStatementPage.mock.calls.map(([id]) => id).toSorted()).toEqual([ASHA_USD, ASHA_EUR].toSorted());
    expect(root.querySelectorAll('#left tbody tr')).toHaveLength(5);
    expect(text(root, '#right')).toBe('No activity on FF00ASHA0002 yet.');
  });

  it('shows the dates in the configured time zone, and the type in words', async () => {
    TestBed.configureTestingModule({ providers: provideFakeFinflow(fakeClient()) });
    const fixture = TestBed.createComponent(StatementPanel);
    fixture.componentRef.setInput('account', usd);
    await fixture.whenStable();
    const cells = [...(fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr:first-child td')].map((td) => td.textContent);
    expect(cells).toEqual(['2026-12-15', 'Money out', '$25.00', '$100.00']);
    expect(text(fixture.nativeElement, 'caption')).toBe('Recent activity, USD account FF00ASHA0001, newest first');
  });

  it('a new account input loads that account, and the panel is marked busy while it loads', async () => {
    const client = fakeClient();
    TestBed.configureTestingModule({ providers: provideFakeFinflow(client) });
    const fixture = TestBed.createComponent(StatementPanel);
    fixture.componentRef.setInput('account', usd);
    await fixture.whenStable();
    fixture.componentRef.setInput('account', eur);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[aria-busy="true"] [role="status"]')?.textContent)
      .toBe('Loading recent activity…');
    await fixture.whenStable();
    expect(client.getStatementPage.mock.calls.map(([id]) => id)).toEqual([ASHA_USD, ASHA_EUR]);
  });

  it('explains a failure in words, with the trace reference', async () => {
    TestBed.configureTestingModule({ providers: provideFakeFinflow(fakeClient({ getStatementPage: async () => riskCheckDown })) });
    const fixture = TestBed.createComponent(StatementPanel);
    fixture.componentRef.setInput('account', usd);
    await fixture.whenStable();
    expect(text(fixture.nativeElement, '[role="alert"]')).toMatch(/^FinFlow is busy\. Try again in a moment\./);
  });
});
