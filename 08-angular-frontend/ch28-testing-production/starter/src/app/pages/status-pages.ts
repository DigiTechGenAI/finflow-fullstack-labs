// Small routed pages. Each has one h1, marked as the page heading that NavigationFocus moves focus to.
import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../core/session';

@Component({
  selector: 'ff-signed-out',
  template: `
    <h1 data-page-heading tabindex="-1">You are signed out</h1>
    @if (session.session().status === 'anonymous') {
      @if (session.endedByApi()) {
        <p data-testid="session-ended">Your session ended. FinFlow did not carry out the request that found this out,
          so if you were confirming a transfer, it was not made and no money was moved.</p>
      } @else {
        <p>FinFlow is not showing any accounts because you are not signed in, or your session has ended.</p>
      }
      <p><button type="button" (click)="session.signIn()">Sign in</button></p>
    } @else {
      <p>You are signed in again. <a routerLink="/accounts">Go to your accounts</a></p>
    }
  `,
  imports: [RouterLink],
})
export class SignedOutPage {
  protected readonly session = inject(SessionStore);
}

@Component({
  selector: 'ff-forbidden',
  imports: [RouterLink],
  template: `
    <h1 data-page-heading tabindex="-1">This page is not available to you</h1>
    <p>Your FinFlow role does not include this area. If you think it should, ask your administrator.</p>
    <p><a routerLink="/">Go to your FinFlow start page</a></p>
  `,
})
export class ForbiddenPage {}

@Component({
  selector: 'ff-not-found',
  imports: [RouterLink],
  template: `
    <h1 data-page-heading tabindex="-1">Page not found</h1>
    <p>There is no FinFlow page at this address, or no account of yours with this number.</p>
    <p><a routerLink="/accounts">Go to your accounts</a></p>
  `,
})
export class NotFoundPage {}

/** Chapter 28: a new version was deployed and this page could not load its part of it, even after one reload. */
@Component({
  selector: 'ff-update-failed',
  template: `
    <h1 data-page-heading tabindex="-1">FinFlow has been updated</h1>
    <p>This page could not load the new version. Nothing you sent has been lost or repeated.</p>
    <p><button type="button" (click)="reload()">Load FinFlow again</button></p>
  `,
})
export class UpdateFailedPage {
  protected reload(): void {
    globalThis.location.assign('/');
  }
}

