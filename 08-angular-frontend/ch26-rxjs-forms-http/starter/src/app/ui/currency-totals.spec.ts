import { TestBed } from '@angular/core/testing';
import { accountsFromApi } from '@finflow/client';
import { CurrencyTotals } from './currency-totals';

describe('CurrencyTotals (presentational)', () => {
  it('totals each currency on its own, exactly', async () => {
    const accounts = accountsFromApi([
      { id: 'a', accountNumber: 'FF1', currency: 'USD', status: 'ACTIVE', balance: '0.10' },
      { id: 'b', accountNumber: 'FF2', currency: 'EUR', status: 'ACTIVE', balance: '50.00' },
      { id: 'c', accountNumber: 'FF3', currency: 'USD', status: 'ACTIVE', balance: '0.20' },
    ]);
    const fixture = TestBed.createComponent(CurrencyTotals);
    fixture.componentRef.setInput('accounts', accounts);
    await fixture.whenStable();
    const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('dl > div')]
      .map((row) => `${row.querySelector('dt')?.textContent}: ${row.querySelector('dd')?.textContent}`);
    expect(rows).toEqual(['Total EUR: €50.00', 'Total USD: $0.30']);
  });
});
