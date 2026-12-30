// Chapter 25. What a single-page app must do by hand that a full page load does for free:
//  - give every page its own title (FinflowTitleStrategy), which screen readers announce;
//  - after a navigation, move keyboard focus to the new page's heading (NavigationFocus), so a keyboard or
//    screen-reader user is not left on the link they activated, in content that has been replaced.
import { DOCUMENT, Injectable, Injector, afterNextRender, inject } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { NavigationEnd, Router, TitleStrategy, type RouterStateSnapshot } from '@angular/router';

@Injectable({ providedIn: 'root' })
export class FinflowTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    const page = this.buildTitle(snapshot);
    this.title.setTitle(page ? `${page} · FinFlow` : 'FinFlow');
  }
}

@Injectable({ providedIn: 'root' })
export class NavigationFocus {
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly document = inject(DOCUMENT);
  private started = false;

  /** Call once, from the shell. The first navigation (page load) keeps the browser's own focus. */
  start(): void {
    if (this.started) return;
    this.started = true;
    let first = true;
    this.router.events.subscribe((event) => {
      if (!(event instanceof NavigationEnd)) return;
      if (first) { first = false; return; }
      afterNextRender(() => this.focusHeading(), { injector: this.injector });
    });
  }

  /** The innermost page heading: the activity's heading when one account replaces another. */
  private focusHeading(): void {
    const headings = this.document.querySelectorAll<HTMLElement>('main [data-page-heading]');
    headings.item(headings.length - 1)?.focus();
  }
}
