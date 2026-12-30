import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fieldErrors, problemFromApi } from '@finflow/client';
import { responses, verdicts } from '../fixtures/recorded.mjs';

test('a business problem: its code, title and trace reference, and no field errors', () => {
  const problem = problemFromApi(responses['transactions-bad-cursor'].body);
  assert.deepEqual({ ...problem, errors: [...problem.errors] }, {
    status: 400, code: 'invalid-cursor', type: 'https://finflow.example/problems/invalid-cursor', title: 'Invalid cursor',
    traceId: 'f2bd298a6b467de1275c723cf6c23d48', errors: [],
  });
});

test('validation errors grouped by field, sorted, without repeats', () => {
  const empty = verdicts.find((v) => v.name === 'empty amount').body;
  assert.deepEqual(fieldErrors(problemFromApi(empty)), {
    amount: ['must be a plain decimal such as 250.00', 'must be at least 0.01', 'must not be blank'],
  });
});

test('every 4xx verdict recorded from the API can be read', () => {
  const problems = verdicts.filter((v) => v.status >= 400).map((v) => problemFromApi(v.body));
  assert.equal(problems.length, 19);
  assert.ok(problems.every((p) => p.code !== null && p.traceId !== null));
  assert.deepEqual([...new Set(problems.map((p) => p.code))].toSorted(), [
    'currency-mismatch', 'insufficient-funds', 'invalid-amount', 'same-account-transfer', 'transfer-limit-exceeded', 'validation-error']);
});

test('anything that is not a FinFlow problem is read safely, not trusted', () => {
  const odd = problemFromApi({ type: 'about:blank', traceId: '<script>', errors: [{ field: 1 }, null] });
  // Chapter 23: an unknown code is 'other', so a switch over ProblemCode stays exhaustive; the raw type is kept for logs.
  assert.deepEqual({ ...odd, errors: [...odd.errors] }, { status: null, code: 'other', type: 'about:blank', title: null, traceId: null, errors: [] });
});
