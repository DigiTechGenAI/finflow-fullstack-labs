// Chapter 4 starter: it works when the network and the API behave. Do not copy it.
fetch('/api/v1/accounts')
  .then(function (response) { return response.json(); })           // no response.ok check
  .then(function (accounts) {
    document.getElementById('spinner').hidden = true;               // only on success: on failure it spins forever
    var list = document.getElementById('account-list');
    accounts.forEach(function (a) {
      list.innerHTML += '<li><div class="account"><h3>' + a.currency + ' account</h3>'
        + '<p>Account number <span class="account-number">' + a.accountNumber + '</span></p>'
        + '<p class="balance">Available balance: <strong>' + Number(a.balance).toFixed(2) + ' ' + a.currency
        + '</strong></p></div></li>';
    });
    return fetch('/api/v1/accounts/' + accounts[0].id + '/transactions?size=100');
  })
  .then(function (response) { return response.json(); })
  .then(function (page) {
    var rows = document.getElementById('rows');
    page.items.forEach(function (tx) {
      rows.innerHTML += '<tr><td>' + tx.createdAt.slice(0, 10) + '</td><th scope="row">Transfer</th><td>'
        + tx.direction + '</td><td>' + Number(tx.amount).toFixed(2) + ' ' + tx.currency + '</td></tr>';
      rows.lastElementChild.style.height = rows.offsetHeight / page.items.length + 'px';   // reads layout every row
    });
  });
