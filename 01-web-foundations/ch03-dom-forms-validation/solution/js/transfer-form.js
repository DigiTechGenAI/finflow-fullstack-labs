// Wires the transfer form. Event delegation: one listener per event type, on the form or on <main>,
// none on individual fields, and no inline handlers (the page's CSP would block them anyway).
import { validateTransfer } from './validation.js';
import { problemToErrors } from './problems.js';
import { clearErrors, renderErrors, renderConfirmation } from './render.js';
import { submitTransfer } from './fake-api.js';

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

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  submittedOnce = true;
  const result = validateTransfer(readForm());
  showClientErrors(result, true);
  if (!result.valid) return;

  const response = await submitTransfer(result.request);
  if (response.status === 201) {
    const payee = form.elements.destinationAccountId.selectedOptions[0].textContent;
    renderConfirmation(form, response.body, payee);
  } else {
    renderErrors(form, problemToErrors(response.body), { focus: true });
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
