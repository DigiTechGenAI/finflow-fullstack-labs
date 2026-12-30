import { TestBed } from '@angular/core/testing';
import { problemFromApi, type Failure } from '@finflow/client';
import { LoadFailure } from './load-failure';
import { riskCheckDown, timeout } from '../../testing/fakes';

async function text(failure: Failure): Promise<string | null> {
  const fixture = TestBed.createComponent(LoadFailure);
  fixture.componentRef.setInput('failure', failure);
  fixture.componentRef.setInput('what', 'Loading your accounts');
  await fixture.whenStable();
  return (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')?.textContent ?? null;
}

describe('LoadFailure (presentational)', () => {
  it('explains each kind of failure, with the trace reference when the API gave one', async () => {
    expect(await text(timeout)).toBe('Loading your accounts took too long. Check your connection and try again.');
    expect(await text({ kind: 'network', attempts: 3 })).toBe('We could not reach FinFlow. Check your connection and try again.');
    expect(await text(riskCheckDown)).toMatch(/^FinFlow is busy\. Try again in a moment\. If you contact us, quote reference [0-9a-f]{32}\.$/);
    expect(await text({ kind: 'bad-response', status: 200, attempts: 1 })).toBe('Something went wrong on our side. Try again later.');
  });

  it('Chapter 28: the web server speaking for an API that is down or too slow says so', async () => {
    const gateway = (status: number, slug: string): Failure => ({
      kind: 'problem', status, attempts: 1, retryAfterSeconds: null,
      problem: problemFromApi({ type: `https://finflow.example/problems/${slug}`, title: 'from nginx', status }),
    });
    const said = 'FinFlow cannot be reached at the moment, so this cannot be shown. Try again in a few minutes.';
    expect(await text(gateway(502, 'gateway-unreachable'))).toBe(said);
    expect(await text(gateway(504, 'gateway-timeout'))).toBe(said);
    // An HTML error page from some other proxy is still "something went wrong", and an unknown problem type is not ours.
    expect(await text({ kind: 'http', status: 502, attempts: 1 })).toBe('Something went wrong on our side. Try again later.');
    expect(await text(gateway(502, 'something-else'))).toBe('Loading your accounts could not be completed.');
  });

  it('shows nothing for a cancelled load: the user has moved on', async () => {
    expect(await text({ kind: 'cancelled', attempts: 1 })).toBeNull();
  });
});
