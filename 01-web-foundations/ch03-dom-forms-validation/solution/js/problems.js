// Turns an API Problem Details body (RFC 9457, Chapter 13) into field errors for the form.
// The API's "detail" is written for developers and may contain internal IDs: it is never shown.

const PREFIX = 'https://finflow.example/problems/';

// Business rules the client cannot check (balance, limits) and rules it checks but the server re-checks.
const BY_TYPE = {
  'invalid-amount': ['amount', 'has more decimal places than the currency allows'],
  'insufficient-funds': ['amount', 'is more than the available balance'],
  'transfer-limit-exceeded': ['amount', 'is above the limit for a single transfer'],
  'currency-mismatch': ['currency', 'must match the currency of the account you send from'],
  'currency-not-supported': ['currency', 'is not available for transfers'],
  'same-account-transfer': ['destinationAccountId', 'must be different from the account you send from'],
};

export const FIELDS = ['sourceAccountId', 'destinationAccountId', 'amount', 'currency', 'reference'];

/** @returns {fields: {field: [message]}, form: string|null} */
export function problemToErrors(problem) {
  const type = typeof problem?.type === 'string' && problem.type.startsWith(PREFIX)
    ? problem.type.slice(PREFIX.length) : null;

  if (type === 'validation-error' && Array.isArray(problem.errors)) {
    const fields = {};
    const unknown = [];
    for (const { field, message } of problem.errors) {
      if (FIELDS.includes(field) && typeof message === 'string') (fields[field] ??= []).push(message);
      else unknown.push(field);
    }
    // One field can fail several constraints, in no guaranteed order: sort for a stable display.
    for (const field of Object.keys(fields)) fields[field] = [...new Set(fields[field])].sort();
    return { fields, form: unknown.length ? generic(problem) : null };
  }
  if (type in BY_TYPE) {
    const [field, message] = BY_TYPE[type];
    return { fields: { [field]: [message] }, form: null };
  }
  return { fields: {}, form: generic(problem) };
}

function generic(problem) {
  const trace = typeof problem?.traceId === 'string' && /^[0-9a-f]{32}$/.test(problem.traceId)
    ? ` If you contact us, quote reference ${problem.traceId}.` : '';
  return `The transfer could not be sent.${trace}`;
}
