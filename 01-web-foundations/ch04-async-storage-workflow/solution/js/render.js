// Shows errors and results in the page. Everything that came from a user or from the API is inserted
// with textContent or createElement: never innerHTML, so it is always text and never markup.
import { FIELDS } from './problems.js';

const LABELS = {
  sourceAccountId: 'From account',
  destinationAccountId: 'To',
  amount: 'Amount',
  currency: 'Currency',
  reference: 'Reference',
};
const TITLE_PREFIX = 'Error: ';

function element(tag, attributes = {}, text) {
  const el = document.createElement(tag);
  for (const [name, value] of Object.entries(attributes)) el.setAttribute(name, value);
  if (text !== undefined) el.textContent = text;
  return el;
}

/** Removes everything renderErrors added, so the form is back to its clean state. */
export function clearErrors(form) {
  document.getElementById('error-summary')?.remove();
  for (const error of form.querySelectorAll('.field-error')) error.remove();
  for (const field of FIELDS) {
    const control = document.getElementById(field);
    if (!control) continue;
    const target = field === 'sourceAccountId' ? control.closest('fieldset') : control;
    target.removeAttribute('aria-invalid');
    const described = (target.getAttribute('aria-describedby') ?? '').split(' ')
      .filter((id) => id && id !== `${field}-error`);
    if (described.length) target.setAttribute('aria-describedby', described.join(' '));
    else target.removeAttribute('aria-describedby');
  }
  if (document.title.startsWith(TITLE_PREFIX)) document.title = document.title.slice(TITLE_PREFIX.length);
}

/**
 * Renders the same markup as Chapter 1's transfer-errors.html: a summary with one link per field,
 * an inline error per field, aria-invalid, aria-describedby and "Error: " in the title.
 * @param errors {fields: {field: [message]}, form: string|null}
 */
export function renderErrors(form, errors, { focus }) {
  const entries = FIELDS.filter((field) => errors.fields[field]?.length)
    .map((field) => [field, errors.fields[field].join('; ')]);
  const count = entries.length + (errors.form ? 1 : 0);
  if (count === 0) return;

  const summary = element('section', {
    class: 'error-summary', 'aria-labelledby': 'error-summary-heading', tabindex: '-1', id: 'error-summary',
  });
  summary.append(
    element('h2', { id: 'error-summary-heading' },
      count === 1 ? 'There is 1 problem with this transfer' : `There are ${count} problems with this transfer`),
    element('p', {}, 'Nothing has been sent. Correct the fields below and send again.'));
  const list = element('ul');
  if (errors.form) list.append(element('li', {}, errors.form));
  for (const [field, message] of entries) {
    const item = element('li');
    item.append(element('a', { href: `#${field}` }, `${LABELS[field]}: ${message}`));
    list.append(item);
  }
  summary.append(list);
  document.getElementById('form-note').before(summary);

  for (const [field, message] of entries) {
    const control = document.getElementById(field);
    const inline = element('p', { id: `${field}-error`, class: 'field-error' }, `Error: ${message}`);
    let target = control;
    if (field === 'sourceAccountId') {
      target = control.closest('fieldset');
      target.querySelector('legend').after(inline);
    } else {
      control.before(inline);
      control.setAttribute('aria-invalid', 'true');
    }
    const described = (target.getAttribute('aria-describedby') ?? '').split(' ').filter(Boolean);
    target.setAttribute('aria-describedby', [...described, `${field}-error`].join(' '));
  }

  document.title = TITLE_PREFIX + document.title;
  if (focus) summary.focus();
}

/** Replaces the form with a confirmation built from the API's response. */
export function renderConfirmation(form, transfer, payeeName, { replayed = false } = {}) {
  const result = element('section', { 'aria-labelledby': 'result-heading', id: 'result' });
  const heading = element('h2', { id: 'result-heading', tabindex: '-1' }, 'Transfer sent');
  const details = element('dl');
  const rows = [
    ['To', payeeName],
    ['Amount', `${transfer.amount} ${transfer.currency}`],
    ['Reference', transfer.reference ?? 'None'],
    ['Status', transfer.status],
  ];
  for (const [term, value] of rows) details.append(element('dt', {}, term), element('dd', {}, value));
  result.append(heading, details);
  if (replayed) result.append(element('p', {}, 'This transfer had already been sent. It was not sent again.'));
  const again = element('p');
  again.append(element('a', { href: 'transfer.html' }, 'Send another transfer'));
  result.append(again);

  document.getElementById('form-note').hidden = true;
  form.hidden = true;
  form.before(result);
  heading.focus();
}
