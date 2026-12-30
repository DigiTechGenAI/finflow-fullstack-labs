// Chapter 26. The checks made before a transfer is sent. The amount stays text until money() makes exact minor units.
import { policyFromApi, toDecimalString } from '@finflow/client';
import { recorded, recordedAccounts } from '../../testing/fakes';
import { parseAmount, transferForm, transferRules, type Destination } from './transfer-rules';

const [usd, eur] = recordedAccounts();
const BEN: Destination = { id: 'bbbbbbbb-0000-4000-8000-000000000001', label: 'Ben, USD account FF00BENC0001', currency: 'USD' };
const destinations: Destination[] = [
  { id: usd!.id, label: 'Your USD account', currency: 'USD' }, { id: eur!.id, label: 'Your EUR account', currency: 'EUR' }, BEN,
];
const policy = policyFromApi(recorded('transfer-policy').body);

function check(value: Partial<{ from: string; to: string; amount: string }>) {
  const form = transferForm();
  form.addValidators(transferRules(() => [usd!, eur!], () => destinations, () => policy));
  form.patchValue(value);
  return form.errors?.['transfer'] ?? null;
}

describe('parseAmount', () => {
  it('makes exact minor units from the text', () => {
    for (const [text, minor] of [['25', 2500n], ['25.5', 2550n], ['25.50', 2550n], [' 0.01 ', 1n], ['10000.00', 1_000_000n]] as const) {
      const parsed = parseAmount(text, 'USD');
      expect('amount' in parsed && parsed.amount.minor).toBe(minor);
    }
    const parsed = parseAmount('0.1', 'USD');
    expect('amount' in parsed && toDecimalString(parsed.amount)).toBe('0.10');
  });

  it('refuses what parseFloat would quietly accept', () => {
    for (const text of ['1e3', '25abc', '0x10', 'Infinity', '1,000.00', '$25', '25.505', '-5', '']) {
      expect(parseAmount(text, 'USD')).toEqual({ error: 'Enter an amount such as 25 or 25.50, without commas or a currency sign.' });
    }
  });

  it('refuses zero', () => {
    expect(parseAmount('0.00', 'USD')).toEqual({ error: 'Enter an amount greater than zero.' });
  });
});

describe('transferRules', () => {
  it('accepts a valid transfer', () => {
    expect(check({ from: usd!.id, to: BEN.id, amount: '25.50' })).toBeNull();
  });

  it('reports the same account on "to"', () => {
    expect(check({ from: usd!.id, to: usd!.id, amount: '5' })).toEqual({ to: 'Choose an account other than the one the money comes from.' });
  });

  it('reports a currency mismatch on "to"', () => {
    expect(check({ from: usd!.id, to: eur!.id, amount: '5' })).toEqual({
      to: 'This account is in EUR; the money comes from a USD account. Choose a USD account.',
    });
  });

  it('reports an amount over the policy limit, with the limit', () => {
    expect(check({ from: usd!.id, to: BEN.id, amount: '10000.01' })).toEqual({ amount: 'The most you can send in one transfer is $10,000.00.' });
    expect(check({ from: usd!.id, to: BEN.id, amount: '10000.00' })).toBeNull();
  });
});
