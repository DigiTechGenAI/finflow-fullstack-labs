// node:test unit tests for the pure modules. Run with: npm run test:unit
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { validateTransfer, MESSAGES } from '../../solution/js/validation.js';
import { problemToErrors } from '../../solution/js/problems.js';

const { cases } = JSON.parse(readFileSync(new URL('../fixtures/transfer-cases.json', import.meta.url), 'utf8'));
const verdicts = JSON.parse(readFileSync(new URL('../fixtures/server-verdicts.json', import.meta.url), 'utf8'));
const CURRENCY = { ASHA_USD: 'USD', ASHA_EUR: 'EUR', BEN_USD: 'USD', BEN_EUR: 'EUR' };

const formInput = ({ request }) => ({
  sourceAccountId: request.sourceAccountId,
  sourceCurrency: CURRENCY[request.sourceAccountId],
  destinationAccountId: request.destinationAccountId ?? '',
  amount: request.amount,
  currency: request.currency,
  reference: request.reference ?? '',
});

for (const c of cases) {
  test(`client: ${c.name}`, () => {
    const result = validateTransfer(formInput(c));
    assert.equal(result.valid, c.client.valid);
    assert.deepEqual(Object.keys(result.errors).sort(), [...c.client.fields].sort());
  });
}

test('the client agrees with the recorded server verdict, or the case says why not', () => {
  const disagreements = [];
  cases.forEach((c, i) => {
    const server = verdicts[i];
    assert.equal(server.name, c.name);
    const serverAccepts = server.status === 201;
    if (c.client.valid !== serverAccepts && !c.note) disagreements.push(c.name);
    if (!c.client.valid) {
      // The server names the same fields, through errors[] or through its problem type.
      const serverFields = Object.keys(problemToErrors(server.body).fields);
      for (const field of c.client.fields) {
        if (!serverFields.includes(field)) disagreements.push(`${c.name}: server did not name ${field}`);
      }
    }
  });
  assert.deepEqual(disagreements, []);
});

test('a valid request keeps the amount as the trimmed string the user typed', () => {
  const result = validateTransfer({
    sourceAccountId: 'a', sourceCurrency: 'USD', destinationAccountId: 'b',
    amount: ' 00025.50 ', currency: 'USD', reference: '',
  });
  assert.equal(result.request.amount, '00025.50');
  assert.equal(typeof result.request.amount, 'string');
  assert.equal('reference' in result.request, false);
});

test('each field reports only its first failing rule', () => {
  const result = validateTransfer({
    sourceAccountId: 'a', sourceCurrency: 'USD', destinationAccountId: '', amount: '12.3.4', currency: 'USD',
  });
  assert.deepEqual(result.errors, {
    destinationAccountId: [MESSAGES.destinationMissing],
    amount: [MESSAGES.amountFormat],
  });
});

test('the smallest amounts are compared exactly, without floating point', () => {
  const check = (amount) => validateTransfer({
    sourceAccountId: 'a', sourceCurrency: 'USD', destinationAccountId: 'b', amount, currency: 'USD',
  }).errors.amount;
  assert.equal(check('0.01'), undefined);
  assert.deepEqual(check('0.0099'), [MESSAGES.amountMinimum]);
  assert.deepEqual(check('0.009'), [MESSAGES.amountMinimum]);
  assert.deepEqual(check('999999999999999.99'), undefined);   // 0.1 + 0.2 style errors cannot happen here
});
