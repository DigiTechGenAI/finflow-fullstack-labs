// Chapter 28 (scenario 10). The web server answers for the API when it cannot (web/default.conf.template): a 502 when
// the API cannot be reached, a 504 when it does not answer in time, both as Problem Details with these types. They
// are FinFlow's own types, but not the API's, so the Chapter 23 client knows them only as code 'other' - and would
// say "... could not be completed". The app says what actually happened instead.
import { failureMessage, type Failure } from '@finflow/client';

export const GATEWAY_PROBLEM_TYPES = [
  'https://finflow.example/problems/gateway-unreachable',
  'https://finflow.example/problems/gateway-timeout',
] as const;

/** True when the failure is the web server speaking for an API that is down or too slow. */
export function isGatewayFailure(failure: Failure): boolean {
  return failure.kind === 'problem' && (GATEWAY_PROBLEM_TYPES as ReadonlyArray<string | null>).includes(failure.problem.type);
}

/** The client's message, except for the gateway's own problems. */
export function loadFailureMessage(failure: Failure, what: string): string | null {
  return isGatewayFailure(failure)
    ? 'FinFlow cannot be reached at the moment, so this cannot be shown. Try again in a few minutes.'
    : failureMessage(failure, what);
}
