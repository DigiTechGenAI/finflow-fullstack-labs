// Loaded only for users with the TELLER role (canMatch + loadComponent). A shell until a later chapter adds the
// teller's features: the Chapter 23 client has no teller operations yet.
import { Component } from '@angular/core';

@Component({
  selector: 'ff-teller-page',
  template: `
    <h1 data-page-heading tabindex="-1">Teller desk</h1>
    <p>Teller tools: customer look-up for your branch arrives in a later chapter.</p>
  `,
})
export default class TellerPage {}
