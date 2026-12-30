// Client-side checks for a transfer. They mirror the API's rules so that users get answers before
// sending; the API still checks everything (Chapter 13). Pure functions: no DOM, so node:test can run them.
//
// Money stays a string. The only arithmetic is on BigInt minor units, which are exact integers.

// The same pattern as CreateTransferRequest.amount on the server.
const AMOUNT_PATTERN = /^\d{1,15}(\.\d{1,4})?$/;

// Decimal places per currency (ISO 4217 minor units) for the currencies FinFlow offers.
export const MINOR_UNITS = { USD: 2, EUR: 2 };

const REFERENCE_MAX = 140;

export const MESSAGES = {
  sourceMissing: 'choose the account to send from',
  destinationMissing: 'choose who receives the money',
  sameAccount: 'must be different from the account you send from',
  amountMissing: 'enter an amount',
  amountFormat: 'must be a plain decimal such as 250.00',
  amountMinimum: 'must be at least 0.01',
  amountScale: (currency) => `can have at most ${MINOR_UNITS[currency]} decimal places for ${currency}`,
  currencyMismatch: 'must match the currency of the account you send from',
  referenceLength: `must be ${REFERENCE_MAX} characters or fewer`,
};

// "25.5" -> 255000n: the amount in ten-thousandths, the finest unit the pattern allows.
function toTenThousandths(amount) {
  const [whole, fraction = ''] = amount.split('.');
  return BigInt(whole + fraction.padEnd(4, '0'));
}

function decimalPlaces(amount) {
  return amount.includes('.') ? amount.split('.')[1].length : 0;
}

/**
 * @param input {sourceAccountId, sourceCurrency, destinationAccountId, amount, currency, reference}
 *              as read from the form; every value a string.
 * @returns {valid, errors: {field: [message]}, request} where request is the body to send.
 */
export function validateTransfer(input) {
  const errors = {};
  const fail = (field, message) => { errors[field] = [message]; };
  const amount = (input.amount ?? '').trim();
  const reference = input.reference ?? '';

  if (!input.sourceAccountId) fail('sourceAccountId', MESSAGES.sourceMissing);

  if (!input.destinationAccountId) fail('destinationAccountId', MESSAGES.destinationMissing);
  else if (input.destinationAccountId === input.sourceAccountId) fail('destinationAccountId', MESSAGES.sameAccount);

  if (amount === '') fail('amount', MESSAGES.amountMissing);
  else if (!AMOUNT_PATTERN.test(amount)) fail('amount', MESSAGES.amountFormat);
  else if (toTenThousandths(amount) < 100n) fail('amount', MESSAGES.amountMinimum);
  else if (input.currency in MINOR_UNITS && decimalPlaces(amount) > MINOR_UNITS[input.currency]) {
    fail('amount', MESSAGES.amountScale(input.currency));
  }

  if (input.sourceCurrency && input.currency !== input.sourceCurrency) fail('currency', MESSAGES.currencyMismatch);

  if (reference.length > REFERENCE_MAX) fail('reference', MESSAGES.referenceLength);

  const valid = Object.keys(errors).length === 0;
  const request = valid ? {
    sourceAccountId: input.sourceAccountId,
    destinationAccountId: input.destinationAccountId,
    amount,                                   // the string the user typed, trimmed: never a number
    currency: input.currency,
    ...(reference === '' ? {} : { reference }),
  } : null;
  return { valid, errors, request };
}
