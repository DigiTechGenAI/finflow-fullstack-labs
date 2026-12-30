// Chapter 28. The shipping build's configuration: checked field by field, origins normalised, and never read before
// it has loaded. Then the production providers end to end: config.json -> FINFLOW_CONFIG -> the token interceptor.
import { HttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationInitStatus } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { environmentProviders } from '../../environments/environment.production';
import { AUTH } from './auth';
import { FINFLOW_CONFIG } from './finflow';
import { FINFLOW_INTERCEPTORS } from './http';
import { CONFIG_SOURCE, ConfigError, ConfigLoader, parseRuntimeConfig } from './runtime-config';
import { oidcSettings } from './sign-in';
import { APP_VERSION } from './version';

const VALID = {
  version: '28.0.0', apiBaseUrl: 'http://localhost:4200', appOrigin: 'http://localhost:4200', timeZone: 'America/New_York',
  oidc: { authority: 'http://localhost:8180/realms/finflow', clientId: 'finflow-web' },
};
const without = (field: string) => Object.fromEntries(Object.entries(VALID).filter(([k]) => k !== field));

describe('parseRuntimeConfig', () => {
  it('accepts a complete configuration', () => {
    expect(parseRuntimeConfig(VALID)).toEqual(VALID);
  });

  it('normalises origins: a trailing slash is not a different origin', () => {
    const config = parseRuntimeConfig({ ...VALID, apiBaseUrl: 'http://localhost:4200/', appOrigin: 'HTTP://LOCALHOST:4200/' });
    expect([config.apiBaseUrl, config.appOrigin]).toEqual(['http://localhost:4200', 'http://localhost:4200']);
  });

  it.each([
    [without('version'), '"version" is missing or empty'],
    [without('apiBaseUrl'), '"apiBaseUrl" is missing or empty'],
    [{ ...VALID, apiBaseUrl: 'localhost:4200' }, '"apiBaseUrl" must be an origin such as https://finflow.example, not localhost:4200'],
    [{ ...VALID, apiBaseUrl: 'http://localhost:4200/api' }, '"apiBaseUrl" must be an origin such as https://finflow.example, not http://localhost:4200/api'],
    [{ ...VALID, appOrigin: '' }, '"appOrigin" is missing or empty'],
    [{ ...VALID, timeZone: 'Mars/Olympus_Mons' }, '"timeZone" is not an IANA time zone: Mars/Olympus_Mons'],
    [{ ...VALID, oidc: { clientId: 'finflow-web' } }, '"oidc.authority" is missing or empty'],
    [{ ...VALID, oidc: { authority: 'http://localhost:8180/realms/finflow' } }, '"oidc.clientId" is missing or empty'],
    ['not an object', 'the file is not a JSON object'],
  ])('refuses %j: %s', (value, message) => {
    expect(() => parseRuntimeConfig(value)).toThrow(new ConfigError(message));
  });
});

describe('ConfigLoader', () => {
  it('refuses to be read before /config.json has loaded, then gives the checked configuration', async () => {
    let release = (_: unknown): void => undefined;
    TestBed.configureTestingModule({ providers: [{ provide: CONFIG_SOURCE, useValue: () => new Promise((r) => { release = r; }) }] });
    const loader = TestBed.inject(ConfigLoader);
    expect(() => loader.current()).toThrow(new ConfigError('the configuration was read before /config.json had loaded'));
    release({ ...VALID, apiBaseUrl: 'http://localhost:4200/' });
    await loader.ready;
    expect(loader.current().apiBaseUrl).toBe('http://localhost:4200');
  });

  it('asks for the file once, however many things wait for it', async () => {
    const source = vi.fn(async () => VALID);
    TestBed.configureTestingModule({ providers: [{ provide: CONFIG_SOURCE, useValue: source }] });
    const loader = TestBed.inject(ConfigLoader);
    await Promise.all([loader.ready, loader.ready, TestBed.inject(ConfigLoader).ready]);
    expect(source).toHaveBeenCalledTimes(1);
  });
});

describe('The shipping build\'s providers (environment.production.ts)', () => {
  async function start(config: unknown) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors(FINFLOW_INTERCEPTORS)), provideHttpClientTesting(),
        ...environmentProviders(),
        { provide: CONFIG_SOURCE, useValue: async () => config },
      ],
    });
    // Run the app initializers, as bootstrap does: ours waits for /config.json, the OIDC library's checks the
    // address for a sign-in callback (there is none here, so it asks Keycloak nothing).
    const init = TestBed.inject(ApplicationInitStatus);
    const done = (init as unknown as { donePromise: Promise<unknown> }).donePromise;
    const http = TestBed.inject(HttpTestingController);
    await done;
    return http;
  }

  it('waits for /config.json, then the API address and version come from it', async () => {
    await start({ ...VALID, apiBaseUrl: 'https://api.finflow.test/', version: '28.1.0' });
    expect(TestBed.inject(FINFLOW_CONFIG)).toEqual({ apiBaseUrl: 'https://api.finflow.test', timeZone: 'America/New_York' });
    expect(TestBed.inject(APP_VERSION)).toBe('28.1.0');
    expect(TestBed.inject(AUTH).session().status).toBe('anonymous');
  });

  it('the token interceptor follows the configured API origin', async () => {
    const http = await start({ ...VALID, apiBaseUrl: 'https://api.finflow.test' });
    vi.spyOn(TestBed.inject(AUTH), 'accessToken').mockReturnValue('token-from-memory');
    const client = TestBed.inject(HttpClient);
    client.get('https://api.finflow.test/api/v1/accounts').subscribe();
    client.get('http://localhost:4200/api/v1/accounts').subscribe();
    expect(http.expectOne('https://api.finflow.test/api/v1/accounts').request.headers.get('Authorization')).toBe('Bearer token-from-memory');
    expect(http.expectOne('http://localhost:4200/api/v1/accounts').request.headers.has('Authorization')).toBe(false);
  });

  it('gives the OIDC library the configured Keycloak and origin', () => {
    const settings = oidcSettings(parseRuntimeConfig(VALID));
    expect([settings.authority, settings.clientId, settings.redirectUrl, settings.postLogoutRedirectUri, settings.responseType])
      .toEqual(['http://localhost:8180/realms/finflow', 'finflow-web', 'http://localhost:4200/', 'http://localhost:4200/signed-out', 'code']);
  });
});
