// Chapter 28. A start-up failure is explained on the page, as text.
import { ConfigError } from './runtime-config';
import { showStartupFailure } from './startup-failure';

describe('showStartupFailure', () => {
  beforeEach(() => {
    document.body.innerHTML = '<ff-root></ff-root>';            // the test's own page, not the app's code
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
  });

  it('a configuration problem: says so, and names the field for whoever deployed it', () => {
    showStartupFailure(new ConfigError('"oidc.authority" is missing or empty'));
    expect(document.querySelector('ff-root')).toBeNull();
    expect([...document.querySelectorAll('#startup-failure h1, #startup-failure p')].map((e) => e.textContent)).toEqual([
      'FinFlow could not start',
      'This copy of FinFlow is not configured correctly. Please try again later; if it keeps happening, contact support.',
      'Configuration problem: "oidc.authority" is missing or empty.',
    ]);
    expect(document.title).toBe('FinFlow could not start');
  });

  it('anything else: a plain message, and no detail', () => {
    showStartupFailure(new Error('<img src=x onerror=alert(1)>'));
    expect(document.querySelectorAll('#startup-failure p')).toHaveLength(1);
    expect(document.querySelector('img')).toBeNull();
  });
});
