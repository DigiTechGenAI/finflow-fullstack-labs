// Chapter 28 (scenario 10: deployment skew). A page loaded before a deployment still knows the old file names. When
// it asks for a lazy chunk the new deployment no longer has, the import fails. The router reports that as a
// NavigationError; this handler loads the page again, once, at the address the user was going to, so the new
// version takes over. If that fails too, it shows a page that says so: never a reload loop.
// A reload ends a session kept in memory (ADR-026): the customer signs in again, with one click while Keycloak's
// session lasts. The alternative, a broken screen, is worse.
import { InjectionToken, inject } from '@angular/core';
import { RedirectCommand, Router, type NavigationError } from '@angular/router';

/** Marks the history entry that was reloaded for an update, so a second failure there is not reloaded again. */
export const RELOADED_FOR_UPDATE = 'finflowReloadedForUpdate';

/** The browser's wording when a dynamic import() fails: Chromium, Firefox, Safari. */
export function isChunkLoadError(error: unknown): boolean {
  return error instanceof Error
    && /dynamically imported module|error loading dynamically imported module|importing a module script failed/i.test(error.message);
}

/** The two things the handler does to the page, behind a token so tests do not reload the test runner. */
export type PageReloader = Readonly<{
  /** The current history entry's state (history.state survives a reload). */
  state(): unknown;
  /** Make `url` the current address, marked, and load it again from the server. */
  reloadAt(url: string): void;
}>;

export const PAGE_RELOADER = new InjectionToken<PageReloader>('PAGE_RELOADER', {
  providedIn: 'root',
  factory: () => ({
    state: () => globalThis.history.state,
    // In a later task: after a failed navigation the router puts the address back, replacing the current history
    // entry, and a mark made now would be replaced with it (the deployment-skew test found that loop).
    reloadAt: (url) => setTimeout(() => {
      globalThis.history.pushState({ [RELOADED_FOR_UPDATE]: true }, '', url);
      globalThis.location.reload();
    }),
  }),
});

/** For withNavigationErrorHandler(). Runs in an injection context (the router calls it with runInInjectionContext). */
export function reloadOnceForUpdate(error: NavigationError): RedirectCommand | void {
  if (!isChunkLoadError(error.error)) return;          // not ours: the router's default handling
  const page = inject(PAGE_RELOADER);
  const router = inject(Router);
  const state = page.state();
  if (typeof state === 'object' && state !== null && (state as Record<string, unknown>)[RELOADED_FOR_UPDATE] === true) {
    return new RedirectCommand(router.parseUrl('/update-failed'), { browserUrl: error.url });   // the address stays the one asked for
  }
  page.reloadAt(error.url);
}
