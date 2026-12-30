// Chapter 28, scenario 10: contract drift. The UI tests run against tests/fixtures/chapter20-responses.json, recorded
// from the Chapter 20 API; the mock API serves them too. If the real API changes and the fixtures do not, every UI
// test still passes and production breaks. This test asks the live API the same questions, through the web
// container as the browser does, and checks three things for each recorded answer:
//   1. the same status and media type;
//   2. the same shape (contract-shape.js): no field renamed, removed, added or retyped;
//   3. the Chapter 23 client still decodes the live answer - the client, not this test, is the judge of "valid".
// When it fails, either the API broke its contract or the fixtures are out of date: re-record them, and the UI tests
// then show what the change breaks.
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { test, expect } from '@playwright/test';
import { accountsFromApi, pageFromApi, policyFromApi, problemFromApi, transferFromApi } from '../../src/libs/finflow-client/index.ts';
import { shapeDifferences } from './contract-shape.js';
import { BEN, EUR, USD, describePage, signIn } from './stack.js';

const RECORDED = JSON.parse(readFileSync(process.env.FINFLOW_FIXTURES ?? 'tests/fixtures/chapter20-responses.json', 'utf8'));
const mediaType = (headers) => (headers['content-type'] ?? '').split(';')[0].trim();
const knownProblem = (body) => {
  const problem = problemFromApi(body);
  if (problem.code === 'other') throw new Error(`not a problem type the client knows: ${problem.type}`);
  return problem;
};
const DECODE = {
  'accounts-unauthenticated': knownProblem,
  accounts: accountsFromApi,
  'transfer-policy': policyFromApi,
  'transactions-page-1': pageFromApi,
  'transactions-page-2': pageFromApi,
  'transactions-empty': pageFromApi,
  'transactions-bad-cursor': knownProblem,
  'transfer-created': transferFromApi,
  'transfer-replayed': transferFromApi,
  'transfer-key-reused-different-body': knownProblem,
  'transfer-risk-check-unavailable': knownProblem,
};

test.afterEach(async ({ page }, info) => describePage(page, info));

test('the comparison itself finds drift: a renamed, a removed and a retyped field', () => {
  const recorded = RECORDED['transfer-created'].body;
  const { amount, currency, ...rest } = recorded;
  const drifted = { ...rest, amountValue: amount, createdAt: 1_766_000_000 };
  expect(shapeDifferences(recorded, drifted)).toEqual([
    '$.amount: recorded, missing live', '$.currency: recorded, missing live',
    '$.createdAt: recorded string, live number', '$.amountValue: live, not recorded',
  ]);
  expect(shapeDifferences(recorded, recorded)).toEqual([]);
});

test('every recorded answer still matches the live API, and the client decodes it @smoke', async ({ page }) => {
  test.setTimeout(120_000);
  const token = await signIn(page);
  const api = page.request;
  const auth = { Authorization: `Bearer ${token}` };
  const transfer = (key, body) => api.post('/api/v1/transfers', { headers: { ...auth, 'Idempotency-Key': key }, data: body });
  // On a stack that has just started, the API's 2-second risk check can time out: 503, "retry later with the same
  // Idempotency-Key" - so that is what this does, as a customer's "Check again" would.
  const transferMade = async (key, body) => {
    for (let attempt = 1; ; attempt++) {
      const answer = await transfer(key, body);
      if (answer.status() !== 503 || attempt === 3) return answer;
      await new Promise((r) => setTimeout(r, 2_000));
    }
  };
  const key = randomUUID();
  const body = { sourceAccountId: USD, destinationAccountId: BEN, amount: '0.10', currency: 'USD', reference: 'Chapter 28 contract' };

  const live = {};
  live['accounts-unauthenticated'] = await api.get('/api/v1/accounts');
  live.accounts = await api.get('/api/v1/accounts', { headers: auth });
  live['transfer-policy'] = await api.get('/api/v1/transfer-policy', { headers: auth });
  live['transfer-created'] = await transferMade(key, body);
  live['transfer-replayed'] = await transfer(key, body);
  live['transfer-key-reused-different-body'] = await transfer(key, { ...body, amount: '0.20' });
  live['transfer-risk-check-unavailable'] = await transfer(randomUUID(), { ...body, reference: 'simulate-outage' });
  // Pages of one, after one more transfer: on a freshly seeded database Asha's USD history may hold a single entry.
  expect((await transferMade(randomUUID(), body)).status()).toBe(201);
  live['transactions-page-1'] = await api.get(`/api/v1/accounts/${USD}/transactions?size=1`, { headers: auth });
  const cursor = (await live['transactions-page-1'].json()).nextCursor;
  expect(cursor, 'Asha has more than one entry, so there is a second page').toEqual(expect.any(String));
  live['transactions-page-2'] = await api.get(`/api/v1/accounts/${USD}/transactions?size=1&cursor=${encodeURIComponent(cursor)}`, { headers: auth });
  live['transactions-empty'] = await api.get(`/api/v1/accounts/${EUR}/transactions?size=2`, { headers: auth });
  live['transactions-bad-cursor'] = await api.get(`/api/v1/accounts/${USD}/transactions?cursor=not-a-cursor`, { headers: auth });

  expect(Object.keys(live).toSorted(), 'one live answer for every recorded one').toEqual(Object.keys(RECORDED).toSorted());
  const report = [];
  for (const [name, response] of Object.entries(live)) {
    const recorded = RECORDED[name];
    const json = await response.json();
    const problems = [];
    if (response.status() !== recorded.status) problems.push(`status: recorded ${recorded.status}, live ${response.status()}`);
    if (mediaType(response.headers()) !== recorded.headers['Content-Type']) {
      problems.push(`media type: recorded ${recorded.headers['Content-Type']}, live ${mediaType(response.headers())}`);
    }
    problems.push(...shapeDifferences(recorded.body, json));
    try {
      DECODE[name](json);
    } catch (error) {
      problems.push(`the client cannot decode it: ${error.message}`);
    }
    report.push(...problems.map((p) => `${name}: ${p}`));
  }
  expect(report).toEqual([]);
});
