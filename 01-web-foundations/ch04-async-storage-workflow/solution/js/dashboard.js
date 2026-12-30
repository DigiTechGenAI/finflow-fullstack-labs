// Loads the dashboard from the API. Each section has four states: loading (aria-busy and a status message),
// loaded, empty, and failed (a message and a Try again button). Money stays the API's string throughout.
import { getAccounts, getTransactions } from './api.js';
import { loadFailure } from './messages.js';

const accounts = document.getElementById('accounts');
const activity = document.getElementById('activity');
const DATE = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });

let ownAccounts = [];
let activityAccount = null;
let nextCursor = null;
let loadingMore = false;

function element(tag, attributes = {}, text) {
  const el = document.createElement(tag);
  for (const [name, value] of Object.entries(attributes)) el.setAttribute(name, value);
  if (text !== undefined) el.textContent = text;
  return el;
}

function status(section, text) {
  section.querySelector('[role="status"]').textContent = text;
}

function busy(section, isBusy) {
  section.setAttribute('aria-busy', String(isBusy));
}

/** Shows a failure with a Try again button that reruns `load` and then puts focus on the section heading. */
function failed(section, message, load) {
  busy(section, false);
  status(section, message);
  const retry = element('button', { type: 'button', class: 'retry' }, 'Try again');
  retry.addEventListener('click', () => {
    retry.remove();
    section.querySelector('h2').focus();
    load();
  }, { once: true });
  section.querySelector('[role="status"]').after(retry);
}

function accountItem(account) {
  const card = element('div', { class: 'account' });
  const number = element('span', { class: 'account-number' }, account.accountNumber);
  const numberLine = element('p', {}, 'Account number ');
  numberLine.append(number);
  const amount = element('strong');
  amount.append(element('data', { value: account.balance }, account.balance), ` ${account.currency}`);
  const balance = element('p', { class: 'balance' }, 'Available balance: ');
  balance.append(amount);
  card.append(element('h3', {}, `${account.currency} account`), numberLine, balance);
  if (account.status !== 'ACTIVE') card.append(element('p', {}, `Status: ${account.status.toLowerCase()}`));
  const item = element('li');
  item.append(card);
  return item;
}

function transactionRow(tx) {
  const own = ownAccounts.find((account) => account.id === tx.counterpartyAccountId);
  const debit = tx.direction === 'DEBIT';
  const other = own ? `your account ${own.accountNumber}` : 'another customer';
  const date = element('td');
  date.append(element('time', { datetime: tx.createdAt }, DATE.format(new Date(tx.createdAt))));
  const row = element('tr');
  row.append(
    date,
    element('th', { scope: 'row' }, `Transfer ${debit ? 'to' : 'from'} ${other}`),
    element('td', {}, debit ? 'Debit' : 'Credit'),
    element('td', {}, `${debit ? '\u2212' : '+'}${tx.amount} ${tx.currency}`),   // text, not arithmetic
  );
  return row;
}

async function loadAccounts() {
  busy(accounts, true);
  status(accounts, 'Loading your accounts…');
  const result = await getAccounts();
  if (result.kind !== 'ok') {
    failed(accounts, loadFailure(result, 'Your accounts'), loadAccounts);
    busy(activity, false);
    status(activity, 'Recent activity appears when your accounts have loaded.');
    return;
  }
  ownAccounts = result.data;
  const list = accounts.querySelector('.accounts');
  list.replaceChildren(...ownAccounts.map(accountItem));
  list.hidden = ownAccounts.length === 0;
  status(accounts, ownAccounts.length === 0 ? 'You have no accounts yet.' : '');
  busy(accounts, false);

  activityAccount = ownAccounts[0] ?? null;
  if (activityAccount) await loadActivity();
  else {
    busy(activity, false);
    status(activity, 'No transfers yet.');
  }
}

async function loadActivity() {
  busy(activity, true);
  status(activity, 'Loading recent transfers…');
  const result = await getTransactions(activityAccount.id);
  if (result.kind !== 'ok') {
    failed(activity, loadFailure(result, 'Recent transfers'), loadActivity);
    return;
  }
  const { items } = result.data;
  activity.querySelector('caption').textContent =
    `Recent transfers, ${activityAccount.currency} account ${activityAccount.accountNumber}, newest first`;
  activity.querySelector('tbody').replaceChildren(...items.map(transactionRow));
  activity.querySelector('.table-scroll').hidden = items.length === 0;
  nextCursor = result.data.nextCursor;
  activity.querySelector('.load-more').hidden = nextCursor === null;
  status(activity, items.length === 0 ? 'No transfers yet.' : '');
  busy(activity, false);
}

async function loadMore(button) {
  if (loadingMore || nextCursor === null) return;            // a second click while loading does nothing
  loadingMore = true;
  busy(activity, true);
  const result = await getTransactions(activityAccount.id, nextCursor);
  loadingMore = false;
  busy(activity, false);
  if (result.kind !== 'ok') {
    status(activity, loadFailure(result, 'More transfers'));
    return;
  }
  const { items } = result.data;
  activity.querySelector('tbody').append(...items.map(transactionRow));
  nextCursor = result.data.nextCursor;
  const count = items.length === 1 ? '1 more transfer shown.' : `${items.length} more transfers shown.`;
  status(activity, nextCursor === null ? `${count} That is all of them.` : count);
  if (nextCursor === null) {
    const hadFocus = document.activeElement === button;
    button.closest('.load-more').hidden = true;
    if (hadFocus) activity.querySelector('.table-scroll').focus();   // do not leave focus on a hidden button
  }
}

activity.addEventListener('click', (event) => {
  const button = event.target.closest('.load-more button');
  if (button) loadMore(button);
});

loadAccounts();
