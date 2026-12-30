// Chapter 28. If the app cannot start - most often because /config.json is missing or wrong - the customer sees a
// plain page that says so, not a blank screen. Built with createElement and textContent: no HTML sink (ADR-027),
// so it works under Trusted Types too. The detail names the field, for whoever deployed it.
import { ConfigError } from './runtime-config';

export function showStartupFailure(error: unknown, doc: Document = globalThis.document): void {
  const main = doc.createElement('main');
  main.id = 'startup-failure';
  const heading = doc.createElement('h1');
  heading.textContent = 'FinFlow could not start';
  const reason = doc.createElement('p');
  reason.textContent = error instanceof ConfigError
    ? 'This copy of FinFlow is not configured correctly. Please try again later; if it keeps happening, contact support.'
    : 'Something went wrong while FinFlow was starting. Please reload the page.';
  main.append(heading, reason);
  if (error instanceof ConfigError) {
    const detail = doc.createElement('p');
    detail.textContent = `Configuration problem: ${error.message}.`;
    main.append(detail);
  }
  doc.querySelector('ff-root')?.replaceWith(main);
  doc.title = 'FinFlow could not start';
  console.error(error);
}
