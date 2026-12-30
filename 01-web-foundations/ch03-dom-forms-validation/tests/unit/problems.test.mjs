import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { problemToErrors } from '../../solution/js/problems.js';
import { RECORDED } from '../../solution/js/recorded-responses.js';

const verdicts = JSON.parse(readFileSync(new URL('../fixtures/server-verdicts.json', import.meta.url), 'utf8'));

test('every problem the API returned maps to a form field, never to the generic message', () => {
  for (const verdict of verdicts.filter((v) => v.status >= 400)) {
    const errors = problemToErrors(verdict.body);
    assert.equal(errors.form, null, verdict.name);
    assert.ok(Object.keys(errors.fields).length > 0, verdict.name);
  }
});

test('the API detail text, which contains internal IDs, is never shown', () => {
  for (const verdict of verdicts.filter((v) => v.status >= 400)) {
    const shown = JSON.stringify(problemToErrors(verdict.body));
    if (verdict.body.detail) assert.ok(!shown.includes(verdict.body.detail), verdict.name);
    assert.ok(!/[0-9a-f]{8}-[0-9a-f]{4}-/.test(shown), verdict.name);
  }
});

test('several messages for one field are de-duplicated and sorted', () => {
  const empty = verdicts.find((v) => v.name === 'empty amount');
  assert.deepEqual(problemToErrors(empty.body).fields.amount, [
    'must be a plain decimal such as 250.00', 'must be at least 0.01', 'must not be blank']);
});

test('an unknown problem gives a generic message with the trace ID, and markup stays a string', () => {
  const errors = problemToErrors({
    type: 'https://finflow.example/problems/something-new', detail: '<img src=x onerror=alert(1)>',
    traceId: '0123456789abcdef0123456789abcdef',
  });
  assert.deepEqual(errors.fields, {});
  assert.equal(errors.form,
    'The transfer could not be sent. If you contact us, quote reference 0123456789abcdef0123456789abcdef.');
});

test('recorded-responses.js is exactly the recorded server verdicts', () => {
  assert.deepEqual(RECORDED.map(({ name, status, body }) => ({ name, status, body })), verdicts);
});

test('no number parsing of money anywhere in the solution scripts', () => {
  const folder = new URL('../../solution/js/', import.meta.url);
  const offenders = [];
  for (const file of readdirSync(folder).filter((f) => f.endsWith('.js'))) {
    readFileSync(new URL(file, folder), 'utf8').split('\n').forEach((line, i) => {
      if (/parseFloat|parseInt|Number\(|\+\s*amount|amount\s*\*|toFixed/.test(line)) offenders.push(`${file}:${i + 1}`);
    });
  }
  assert.deepEqual(offenders, []);
});
