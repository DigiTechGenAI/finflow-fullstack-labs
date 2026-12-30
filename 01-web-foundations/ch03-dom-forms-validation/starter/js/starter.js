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
  // "Send" it, then echo what the user typed back into the page.
  box.innerHTML = 'Sent ' + amount + ' ' + form.elements.currency.value +
    '. Reference: ' + form.elements.reference.value;                          // XSS: user text as HTML
  return false;
}
