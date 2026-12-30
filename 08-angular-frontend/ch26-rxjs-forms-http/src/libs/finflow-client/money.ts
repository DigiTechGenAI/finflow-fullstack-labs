// Money in the browser client (Chapter 21): never a JavaScript number. JSON carries a decimal string ("97.50");
// arithmetic uses BigInt minor units (9750n cents). Chapter 23 adds a *brand*: Money can only be made by the
// functions in this module, so a plain { minor, currency } object, a string or a number cannot be passed where
// Money is expected. The brand exists only for the type checker; at run time a Money is a frozen object.

/** Decimal places per currency (ISO 4217 minor units) for the currencies FinFlow offers. */
export const CURRENCIES = Object.freeze({ USD: 2, EUR: 2 } as const);
export type Currency = keyof typeof CURRENCIES;

declare const moneyBrand: unique symbol;
export type Money = Readonly<{ minor: bigint; currency: Currency }> & { readonly [moneyBrand]: true };

const DECIMAL = /^(-?)(\d{1,15})(?:\.(\d+))?$/;

export function isCurrency(value: unknown): value is Currency {
  return typeof value === 'string' && Object.hasOwn(CURRENCIES, value);
}

function digitsOf(currency: unknown): number {
  if (!isCurrency(currency)) throw new RangeError(`Unsupported currency: ${String(currency)}`);
  return CURRENCIES[currency];
}

/** A Money value from an amount in minor units (a BigInt): fromMinor(9750n, 'USD') is 97.50 USD. */
export function fromMinor(minor: bigint, currency: Currency): Money {
  if (typeof minor !== 'bigint') throw new TypeError('Minor units must be a BigInt');
  digitsOf(currency);
  return Object.freeze({ minor, currency }) as Money;
}

/**
 * Parses a decimal string such as "97.50" or "-2.5". The parameters are `unknown` on purpose: this function is
 * where untrusted text from the network becomes Money, so it checks everything the type would otherwise promise.
 * Extra decimal places are accepted only if they are zeros ("25.0000"); "25.005" is refused, never rounded.
 */
export function money(amount: unknown, currency: unknown): Money {
  if (typeof amount !== 'string') {
    throw new TypeError(`Amounts must be decimal strings, not ${typeof amount}`);
  }
  const digits = digitsOf(currency);
  const match = DECIMAL.exec(amount);
  if (!match) throw new RangeError(`Not a decimal amount: "${amount}"`);
  const [, sign = '', whole = '', fraction = ''] = match;
  const significant = fraction.replace(/0+$/, '');
  if (significant.length > digits) {
    throw new RangeError(`${amount} has more than ${digits} decimal places for ${String(currency)}`);
  }
  const minor = BigInt(whole + significant.padEnd(digits, '0'));
  return fromMinor(sign === '-' ? -minor : minor, currency as Currency);
}

export const zero = (currency: Currency): Money => fromMinor(0n, currency);

function sameCurrency(a: Money, b: Money): void {
  if (a.currency !== b.currency) {
    throw new RangeError(`Cannot combine ${a.currency} and ${b.currency}`);
  }
}

export function add(a: Money, b: Money): Money {
  sameCurrency(a, b);
  return fromMinor(a.minor + b.minor, a.currency);
}

export function subtract(a: Money, b: Money): Money {
  sameCurrency(a, b);
  return fromMinor(a.minor - b.minor, a.currency);
}

export const negate = (a: Money): Money => fromMinor(-a.minor, a.currency);

/** -1, 0 or 1, for sorting. Money of different currencies cannot be compared. */
export function compare(a: Money, b: Money): -1 | 0 | 1 {
  sameCurrency(a, b);
  return a.minor < b.minor ? -1 : a.minor > b.minor ? 1 : 0;
}

/** Value equality: two Money objects are never === unless they are the same object. */
export const equals = (a: Money, b: Money): boolean => a.currency === b.currency && a.minor === b.minor;

/** The sum of a list of Money in one currency. An empty list sums to zero in that currency. */
export const sum = (amounts: ReadonlyArray<Money>, currency: Currency): Money => amounts.reduce(add, zero(currency));

/** "97.50", "-0.05": the exact decimal string, as the API expects it. */
export function toDecimalString({ minor, currency }: Money): string {
  const digits = digitsOf(currency);
  const sign = minor < 0n ? '-' : '';
  const units = (minor < 0n ? -minor : minor).toString().padStart(digits + 1, '0');
  return digits === 0
    ? sign + units
    : `${sign}${units.slice(0, -digits)}.${units.slice(-digits)}`;
}

const formatters = new Map<string, Intl.NumberFormat>();
const DEFAULT_FORMAT = Object.freeze({ locale: 'en-US' });

/** For display only. Intl.NumberFormat is given the decimal *string*, which it formats exactly. */
export function format(amount: Money, overrides: { locale?: string } = {}): string {
  const { locale } = { ...DEFAULT_FORMAT, ...overrides };
  const key = `${locale}|${amount.currency}`;
  let formatter = formatters.get(key);
  if (!formatter) {
    formatter = new Intl.NumberFormat(locale, { style: 'currency', currency: amount.currency });
    formatters.set(key, formatter);
  }
  // Intl.NumberFormat.format accepts a decimal string (Intl.StringNumericLiteral) and keeps all its digits.
  return formatter.format(toDecimalString(amount) as Intl.StringNumericLiteral);
}
