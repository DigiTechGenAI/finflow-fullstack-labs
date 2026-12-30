// Chapter 3 starter: it works with a mouse and a well-behaved user. Do not copy it.
var form;

document.addEventListener('DOMContentLoaded', function () {
  form = document.querySelector('main form');
  // One listener per field, and an alert while the user is still typing.
  form.querySelectorAll('input, select').forEach(function (field) {
    field.addEventListener('input', function () {
      if (field.name === 'amount' && isNaN(parseFloat(field.value))) alert('Amount must be a number');
    });
  });
});

function sendMoney() {
  var amount = parseFloat(form.elements.amount.value);          // money as a binary floating-point number
  var errors = [];
  if (!form.elements.destinationAccountId.value) errors.push('Please choose a payee');
  if (!(amount > 0)) errors.push('Amount is invalid');
  var box = document.getElementById('form-note');
  if (errors.length) {
    box.innerHTML = '<span style="color:red">' + errors.join('<br>') + '</span>';   // colour only, no links
    return false;
  }
  var body = {
    sourceAccountId: form.querySelector('input[name="sourceAccountId"]:checked').value,
    destinationAccountId: form.elements.destinationAccountId.value,
    amount: String(amount),                                      // "25" for 25.00; 12.3 for "12.3.4"
    currency: form.elements.currency.value,
    reference: form.elements.reference.value
  };
  localStorage.setItem('lastTransfer', JSON.stringify(body));     // "for convenience"
  fetch('/api/v1/transfers', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': String(Math.random()) },   // new key per click
    body: JSON.stringify(body)
  })
    .then(function (response) { return response.json(); })
    .then(function (t) {
      box.innerHTML = 'Sent ' + t.amount + ' ' + t.currency + '. Reference: ' + t.reference;      // XSS: API text as HTML
    });
  return false;
}
