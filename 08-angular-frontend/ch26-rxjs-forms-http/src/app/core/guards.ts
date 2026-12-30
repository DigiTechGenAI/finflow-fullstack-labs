// Route guards. They keep users away from screens that would only fail, and keep code they cannot use from being
// downloaded (canMatch runs before loadComponent). They are not security: anyone can change the JavaScript in
// their own browser. The API checks every request again (Chapters 16-17).
import { inject } from '@angular/core';
import { RedirectCommand, Router, type CanMatchFn, type UrlTree } from '@angular/router';
import { SessionStore, type Role } from './session';

/**
 * Show the page at `path`, but keep the address the user asked for in the address bar (browserUrl), so that what
 * they typed or followed stays visible and a reload asks again. Guards that run while routes are matched
 * (canMatch) have no finalUrl yet, so the URL being navigated to (extractedUrl) is used.
 */
export function showInstead(path: string, requested?: string | UrlTree): RedirectCommand {
  const router = inject(Router);
  const navigation = router.currentNavigation();
  const browserUrl = requested ?? navigation?.finalUrl ?? navigation?.extractedUrl;
  return new RedirectCommand(router.parseUrl(path), browserUrl === undefined ? {} : { browserUrl });
}

export function requireRole(role: Role): CanMatchFn {
  return () => {
    const session = inject(SessionStore);
    const router = inject(Router);
    if (session.session().status === 'anonymous') return new RedirectCommand(router.parseUrl('/signed-out'));
    return session.has(role) ? true : showInstead('/forbidden');
  };
}
