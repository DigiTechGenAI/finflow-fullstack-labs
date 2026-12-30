import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import * as client from '@finflow/client';

// The folder the package name resolves to: src/, or starter/src/ under --conditions=finflow-starter.
const SRC = dirname(fileURLToPath(import.meta.resolve('@finflow/client')));

// Chapter 23: only values are listed; the exported *types* (Money, Result, ...) do not exist at run time.
test('the public API is exactly what index.ts exports', () => {
  assert.deepEqual(Object.keys(client).toSorted(), [
    'ACCOUNT_STATUSES', 'CURRENCIES', 'DEFAULT_RETRY', 'DIRECTIONS', 'DecodeError', 'PROBLEM_CODES', 'TRANSFER_STATUSES',
    'accountFromApi', 'accountsFromApi', 'activeAccounts', 'add', 'assertNever', 'byDay', 'checkLimit',
    'compare', 'createClient', 'createLatest', 'dayOf', 'delayBefore', 'entryFromApi', 'equals', 'exclusive',
    'failureMessage', 'fieldErrors', 'format', 'fromMinor', 'isCurrency', 'isTransient', 'money', 'negate', 'newestFirst',
    'pageFromApi', 'policyFromApi', 'problemFromApi', 'subtract', 'sum', 'toDecimalString', 'totals', 'totalsByCurrency',
    'transferFromApi', 'transferRequest', 'withRetry', 'withRunningBalance', 'zero']);
});

test('files behind the public API cannot be imported by name', async () => {
  await assert.rejects(import('@finflow/client/src/http.ts'), { code: 'ERR_PACKAGE_PATH_NOT_EXPORTED' });
  await assert.rejects(import('@finflow/client/src/money.ts'), { code: 'ERR_PACKAGE_PATH_NOT_EXPORTED' });
});

test('a module is evaluated once: every import gets the same bindings', async () => {
  const again = await import('@finflow/client');
  assert.equal(again.money, client.money);
  assert.equal(again.CURRENCIES, client.CURRENCIES);
  assert.ok(Object.isFrozen(client.CURRENCIES));
});

test('imports between the package\'s modules form no cycle', () => {
  const files = readdirSync(SRC).filter((f) => f.endsWith('.ts'));
  assert.ok(files.length >= 10, `expected the package's modules in ${SRC}, found ${files.length}`);
  const imports = Object.fromEntries(files.map((file) => [file,
    [...readFileSync(join(SRC, file), 'utf8').matchAll(/^\s*(?:import|export)\s+(?!type\b)[^;]*?from\s+'\.\/([\w-]+\.ts)'/gm)].map((m) => m[1])]));
  const cycles = [];
  const visit = (file, path) => {
    if (path.includes(file)) { cycles.push([...path.slice(path.indexOf(file)), file].join(' -> ')); return; }
    for (const next of imports[file] ?? []) visit(next, [...path, file]);
  };
  files.forEach((file) => visit(file, []));
  assert.deepEqual(cycles, []);
});

test('why cycles matter: a constant used while its module is still loading is in its temporal dead zone', async () => {
  await assert.rejects(import('../fixtures/cycle/a.js'), {
    name: 'ReferenceError', message: "Cannot access 'LIMIT' before initialization" });
});
