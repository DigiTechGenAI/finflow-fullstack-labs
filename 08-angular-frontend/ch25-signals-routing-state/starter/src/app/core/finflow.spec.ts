import { TestBed } from '@angular/core/testing';
import { FINFLOW_CLIENT, provideFinflow } from './finflow';
import { fakeClient, provideFakeFinflow } from '../../testing/fakes';

describe('FINFLOW_CLIENT', () => {
  it('cannot be created without a configuration, and the error names what is missing', () => {
    expect(() => TestBed.inject(FINFLOW_CLIENT)).toThrowError(/No provider found for `InjectionToken FINFLOW_CONFIG`|NullInjectorError.*FINFLOW_CONFIG/);
  });

  it('is the Chapter 23 client, created once for the app from the configuration', () => {
    TestBed.configureTestingModule({ providers: [provideFinflow({ apiBaseUrl: 'http://finflow.test', timeZone: 'UTC' })] });
    const client = TestBed.inject(FINFLOW_CLIENT);
    expect(Object.keys(client).toSorted()).toEqual(['getAccounts', 'getStatementPage', 'getTransferPolicy', 'postTransfer']);
    expect(TestBed.inject(FINFLOW_CLIENT)).toBe(client);
  });

  it('can be replaced by a fake without changing any component or store', () => {
    const fake = fakeClient();
    TestBed.configureTestingModule({ providers: provideFakeFinflow(fake) });
    expect(TestBed.inject(FINFLOW_CLIENT)).toBe(fake);
  });
});
