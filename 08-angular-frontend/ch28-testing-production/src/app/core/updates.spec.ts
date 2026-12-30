// Chapter 28 (scenario 10: deployment skew). A missing lazy chunk reloads the page once; a second failure on the
// reloaded page shows "FinFlow has been updated" instead of reloading again.
import { TestBed } from '@angular/core/testing';
import { NavigationError, RedirectCommand, Router, provideRouter } from '@angular/router';
import { PAGE_RELOADER, RELOADED_FOR_UPDATE, isChunkLoadError, reloadOnceForUpdate } from './updates';

const CHROMIUM = new TypeError('Failed to fetch dynamically imported module: http://localhost:4200/chunk-OLD.js');
const failure = (error: unknown) => new NavigationError(1, '/transfers/new', error);

function handlerWith(state: unknown) {
  const reloadAt = vi.fn();
  TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: PAGE_RELOADER, useValue: { state: () => state, reloadAt } }] });
  const handle = (error: NavigationError) => TestBed.runInInjectionContext(() => reloadOnceForUpdate(error));
  return { reloadAt, handle };
}

describe('isChunkLoadError', () => {
  it('recognises the browsers\' wording for a failed dynamic import, and nothing else', () => {
    expect(isChunkLoadError(CHROMIUM)).toBe(true);
    expect(isChunkLoadError(new TypeError('error loading dynamically imported module: x.js'))).toBe(true);
    expect(isChunkLoadError(new TypeError('Importing a module script failed.'))).toBe(true);
    expect(isChunkLoadError(new Error('Cannot match any routes'))).toBe(false);
    expect(isChunkLoadError('Failed to fetch dynamically imported module')).toBe(false);
  });
});

describe('reloadOnceForUpdate', () => {
  it('a missing chunk: load the address the user was going to, once, from the server', () => {
    const { reloadAt, handle } = handlerWith(null);
    expect(handle(failure(CHROMIUM))).toBeUndefined();
    expect(reloadAt).toHaveBeenCalledExactlyOnceWith('/transfers/new');
  });

  it('a missing chunk again, after that reload: no second reload, the "updated" page instead', () => {
    const { reloadAt, handle } = handlerWith({ [RELOADED_FOR_UPDATE]: true, navigationId: 1 });
    const result = handle(failure(CHROMIUM));
    expect(reloadAt).not.toHaveBeenCalled();
    expect(result).toBeInstanceOf(RedirectCommand);
    const command = result as RedirectCommand;
    expect(TestBed.inject(Router).serializeUrl(command.redirectTo)).toBe('/update-failed');
    expect(command.navigationBehaviorOptions?.browserUrl).toBe('/transfers/new');
  });

  it('any other navigation error is not its business', () => {
    const { reloadAt, handle } = handlerWith(null);
    expect(handle(failure(new Error('Cannot match any routes')))).toBeUndefined();
    expect(reloadAt).not.toHaveBeenCalled();
  });
});
