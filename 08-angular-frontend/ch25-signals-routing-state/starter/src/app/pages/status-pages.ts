// Small routed pages. Each has one h1, marked as the page heading that NavigationFocus moves focus to.
import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'ff-signed-out',
  template: `
    <h1 data-page-heading tabindex="-1">You are signed out</h1>
    <p>Your session has ended, so FinFlow is not showing your accounts. Sign in again to continue.</p>
    <p>(Educational simulation: sign-in is added in Chapter 26. Reload the page to start a new simulated session.)</p>
  `,
})
export class SignedOutPage {}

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

@Component({
  selector: 'ff-transfers-placeholder',
  template: `
    <h1 data-page-heading tabindex="-1">Move money</h1>
    <p>Transfers between your accounts arrive in Chapter 26, with the transfer form.</p>
  `,
})
export class TransfersPlaceholder {}
