// Renders a statement with the package, in the browser, from the recorded Chapter 20 responses.
import { accountsFromApi, format, pageFromApi, totals, withRunningBalance, byDay } from '@finflow/client';

const params = new URLSearchParams(location.search);
const timeZone = params.get('tz') ?? 'UTC';

const responses = await (await fetch('/tests/fixtures/chapter20-responses.json')).json();
const [account] = accountsFromApi(responses.accounts.body);
const { entries } = pageFromApi(responses['transactions-page-1'].body);

const dayByEntry = new Map(byDay(entries, timeZone, account.currency)
  .flatMap(({ day, entries: dayEntries }) => dayEntries.map((e) => [e.entryId, day])));

document.querySelector('#balance').textContent = format(account.balance);
document.querySelector('#lines').replaceChildren(...withRunningBalance(entries, account.balance).map(({ entry, balanceAfter }) => {
  const row = document.createElement('tr');
  for (const text of [dayByEntry.get(entry.entryId), entry.direction, format(entry.amount), format(balanceAfter)]) {
    row.append(Object.assign(document.createElement('td'), { textContent: text }));
  }
  return row;
}));
const sums = totals(entries, account.currency);
for (const name of ['credits', 'debits', 'net']) document.querySelector(`#${name}`).textContent = format(sums[name]);
document.documentElement.dataset.ready = 'true';
