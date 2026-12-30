// Loaded only for users with the ADMIN role (canMatch + loadComponent). A shell until a later chapter.
import { Component } from '@angular/core';

@Component({
  selector: 'ff-admin-page',
  template: `
    <h1 data-page-heading tabindex="-1">Administration</h1>
    <p>Administration tools: the audit log and account freezes arrive in a later chapter.</p>
  `,
})
export default class AdminPage {}
