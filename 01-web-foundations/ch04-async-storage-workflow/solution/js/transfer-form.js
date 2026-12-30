// Wires the transfer form and sends it to the API with fetch (api.js). Event delegation: one listener per
// event type, on the form or on <main>, none on individual fields, and no inline handlers (the page's CSP would block them anyway).
import { validateTransfer } from './validation.js';
import { problemToErrors } from './problems.js';
import { clearErrors, renderErrors, renderConfirmation } from './render.js';
import { postTransfer } from './api.js';
import { transferNotConfirmed } from './messages.js';

const form = document.querySelector('main form');
const main = document.querySelector('main');
let submittedOnce = false;

// With JavaScript running, this script validates; without it, the browser's own checks still work.
form.noValidate = true;

function readForm() {
  const source = form.querySelector('input[name="sourceAccountId"]:checked');
  return {
    sourceAccountId: source?.value ?? '',
    sourceCurrency: source?.dataset.currency ?? '',
    destinationAccountId: form.elements.destinationAccountId.value,
    amount: form.elements.amount.value,
    currency: form.elements.currency.value,
    reference: form.elements.reference.value,
  };
}

function showClientErrors(result, focus) {
  clearErrors(form);
  if (!result.valid) renderErrors(form, { fields: result.errors, form: null }, { focus });
}

// One Idempotency-Key per transfer attempt (Chapter 13). It is kept while the outcome is unknown, so that
// sending again cannot create a second transfer, and replaced once the API has given a final answer or the
// user has changed the request (the API rejects a reused key with a different body).
let pending = null;            // { key, body }
let sending = false;

const sameBody = (a, b) => JSON.stringify(a) === JSON.stringify(b);

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  if (sending) return;                                    // a double click sends one request
  submittedOnce = true;
  const result = validateTransfer(readForm());
  showClientErrors(result, true);
  if (!result.valid) return;

  if (!pending || !sameBody(pending.body, result.request)) {
    pending = { key: crypto.randomUUID(), body: result.request };
  }
  sending = true;
  form.setAttribute('aria-busy', 'true');
  const response = await postTransfer(pending.body, pending.key);
  sending = false;
  form.removeAttribute('aria-busy');

  if (response.kind === 'ok') {
    pending = null;
    const payee = form.elements.destinationAccountId.selectedOptions[0].textContent;
    renderConfirmation(form, response.data, payee, {
      replayed: response.headers.get('Idempotent-Replayed') === 'true',
    });
  } else if (response.kind === 'problem' && response.status < 500) {
    pending = null;                                       // a final answer: this request will never succeed
    renderErrors(form, problemToErrors(response.problem), { focus: true });
  } else {
    // Outcome unknown (no answer, timeout, an error page) or "retry later" (503): keep the key.
    renderErrors(form, { fields: {}, form: transferNotConfirmed(response) }, { focus: true });
  }
});

form.addEventListener('change', (event) => {
  // The currency follows the account it is sent from.
  if (event.target.name === 'sourceAccountId') form.elements.currency.value = event.target.dataset.currency;
  // Re-check only after the first attempt: no errors while someone is still filling the form in.
  if (submittedOnce) showClientErrors(validateTransfer(readForm()), false);
});

main.addEventListener('click', (event) => {
  // A summary link moves focus to its field explicitly, in every browser.
  const link = event.target.closest('#error-summary a[href^="#"]');
  if (!link) return;
  event.preventDefault();
  const field = document.getElementById(link.getAttribute('href').slice(1));
  field.focus();
  field.scrollIntoView({ block: 'center' });
});
