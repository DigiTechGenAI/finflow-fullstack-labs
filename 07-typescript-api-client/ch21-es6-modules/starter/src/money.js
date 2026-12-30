// Money in the browser client. The same rule as Chapter 3 and the Java Money class (Chapter 5): an amount is
// never a JavaScript number. JSON carries it as a decimal string ("97.50"); arithmetic uses BigInt minor units
// (9750n cents), which are exact integers of any size. A Money value is a frozen { minor, currency } object.

/** Decimal places per currency (ISO 4217 minor units) for the currencies FinFlow offers. */
export const CURRENCIES = Object.freeze({ USD: 2, EUR: 2 });

const DECIMAL = /^(-?)(\d{1,15})(?:\.(\d+))?$/;

function digitsOf(currency) {
  const digits = CURRENCIES[currency];
  if (digits === undefined) throw new RangeError(`Unsupported currency: ${currency}`);
  return digits;
}

/** A Money value from an amount in minor units (a BigInt): fromMinor(9750n, 'USD') is 97.50 USD. */
export function fromMinor(minor, currency) {
  if (typeof minor !== 'bigint') throw new TypeError('Minor units must be a BigInt');
  digitsOf(currency);
  return Object.freeze({ minor, currency });
}

/**
 * Parses a decimal string such as "97.50" or "-2.5". Numbers are refused: by the time an amount is a
 * Number, it may already have been rounded. Extra decimal places are accepted only if they are zeros
 * ("25.0000" is 25.00 USD); "25.005" is refused, never rounded.
 */
export function money(amount, currency) {
  if (typeof amount !== 'string') {
    throw new TypeError(`Amounts must be decimal strings, not ${typeof amount}`);
  }
  const digits = digitsOf(currency);
  const match = DECIMAL.exec(amount);
  if (!match) throw new RangeError(`Not a decimal amount: "${amount}"`);
  const [, sign, whole, fraction = ''] = match;
  const significant = fraction.replace(/0+$/, '');
  if (significant.length > digits) {
    throw new RangeError(`${amount} has more than ${digits} decimal places for ${currency}`);
  }
  const minor = BigInt(whole + significant.padEnd(digits, '0'));
  return fromMinor(sign === '-' ? -minor : minor, currency);
}

export const zero = (currency) => fromMinor(0n, currency);

function sameCurrency(a, b) {
  if (a.currency !== b.currency) {
    throw new RangeError(`Cannot combine ${a.currency} and ${b.currency}`);
  }
}

export function add(a, b) {
  sameCurrency(a, b);
  return fromMinor(a.minor + b.minor, a.currency);
}

export function subtract(a, b) {
  sameCurrency(a, b);
  return fromMinor(a.minor - b.minor, a.currency);
}

export const negate = (a) => fromMinor(-a.minor, a.currency);

/** -1, 0 or 1, for sorting. Money of different currencies cannot be compared. */
export function compare(a, b) {
  sameCurrency(a, b);
  return a.minor < b.minor ? -1 : a.minor > b.minor ? 1 : 0;
}

/**
 * Value equality. Two Money objects are never === unless they are the same object, so JavaScript has
 * no equals() to override: compare the fields.
 */
export const equals = (a, b) => a.currency === b.currency && a.minor === b.minor;

/** The sum of a list of Money in one currency. An empty list sums to zero in that currency. */
export function sum(amounts, currency) {
  // Quicker than BigInt, and toFixed(2) tidies the result.
  const total = amounts.reduce((running, amount) => running + parseFloat(toDecimalString(amount)), 0);
  return money(total.toFixed(2), currency);
}

/** "97.50", "-0.05": the exact decimal string, as the API expects it. */
export function toDecimalString({ minor, currency }) {
  const digits = digitsOf(currency);
  const sign = minor < 0n ? '-' : '';
  const units = (minor < 0n ? -minor : minor).toString().padStart(digits + 1, '0');
  return digits === 0
    ? sign + units
    : `${sign}${units.slice(0, -digits)}.${units.slice(-digits)}`;
}

// One formatter per locale and currency, created on first use and kept in this closure-scoped Map:
// Intl.NumberFormat objects are expensive to create and cheap to reuse.
const formatters = new Map();

const DEFAULT_FORMAT = { locale: 'en-US' };

/**
 * For display only: "$97.50", "1.234,50 €". Intl.NumberFormat is given the decimal *string*, which it
 * formats exactly; given a Number, it would format whatever the Number had become.
 */
export function format(amount, overrides = {}) {
  const { locale } = Object.assign(DEFAULT_FORMAT, overrides);
  const key = `${locale}|${amount.currency}`;
  let formatter = formatters.get(key);
  if (!formatter) {
    formatter = new Intl.NumberFormat(locale, { style: 'currency', currency: amount.currency });
    formatters.set(key, formatter);
  }
  return formatter.format(toDecimalString(amount));
}
