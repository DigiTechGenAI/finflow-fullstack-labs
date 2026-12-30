import { money } from '@finflow/client';
import { MoneyPipe } from './money.pipe';

describe('MoneyPipe', () => {
  const pipe = new MoneyPipe();

  it('shows every cent of the largest amount the API accepts', () => {
    // 999,999,999,999,999.99 has 17 significant digits: a JavaScript number would show 1,000,000,000,000,000.00.
    expect(pipe.transform(money('999999999999999.99', 'USD'))).toBe('$999,999,999,999,999.99');
  });

  it('formats each currency in its own way, and in the locale asked for', () => {
    expect(pipe.transform(money('50.00', 'EUR'))).toBe('€50.00');
    expect(pipe.transform(money('1234.50', 'EUR'), 'de-DE')).toBe('1.234,50\u00a0€');
    expect(pipe.transform(money('-0.05', 'USD'))).toBe('-$0.05');
  });
});
