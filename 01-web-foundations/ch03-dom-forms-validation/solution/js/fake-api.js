// Stands in for POST /api/v1/transfers until Chapter 4 replaces it with fetch.
// A request that matches a recorded case gets the API's real recorded answer; any other valid request
// gets a simulated 201 built from the request and marked "simulated". It is async because fetch will be.
import { RECORDED } from './recorded-responses.js';

const KEYS = ['sourceAccountId', 'destinationAccountId', 'amount', 'currency', 'reference'];
const same = (a, b) => KEYS.every((key) => (a[key] ?? null) === (b[key] ?? null));

export async function submitTransfer(request) {
  const recorded = RECORDED.find((entry) => same(entry.request, request));
  if (recorded) return structuredClone({ status: recorded.status, body: recorded.body });
  return {
    status: 201,
    body: { id: 'simulated', status: 'COMPLETED', ...request, reference: request.reference ?? null, simulated: true },
  };
}
