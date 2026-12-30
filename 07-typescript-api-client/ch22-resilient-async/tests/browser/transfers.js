// A screen in miniature: switching accounts (latest wins) and sending a transfer (one at a time, one key per transfer).
import { createClient, createLatest, exclusive, format, money, transferRequest } from '@finflow/client';

const client = createClient({ baseUrl: location.origin, timeoutMs: 2000 });
const statementStatus = document.querySelector('#statement-status');
const list = document.querySelector('#statement');
const loadStatement = createLatest();

for (const button of document.querySelectorAll('[data-account]')) {
  button.addEventListener('click', async () => {
    const accountId = button.dataset.account;
    statementStatus.textContent = 'Loading…';
    const result = await loadStatement((signal) => client.getStatementPage(accountId, { signal }));
    if (result.kind === 'cancelled') return;                      // the user moved on: show nothing
    if (result.kind !== 'ok') {
      statementStatus.textContent = 'The statement could not be loaded.';
      return;
    }
    list.dataset.account = accountId;
    list.replaceChildren(...result.value.entries.map((entry) =>
      Object.assign(document.createElement('li'), { textContent: `${entry.direction} ${format(entry.amount)}` })));
    statementStatus.textContent = `${result.value.entries.length} entries`;
  });
}

// The key belongs to the transfer, not to the click: it is kept until the outcome is known.
let pendingKey = null;
const sendStatus = document.querySelector('#send-status');
const send = exclusive(async () => {
  pendingKey ??= crypto.randomUUID();
  sendStatus.textContent = 'Sending…';
  const body = transferRequest({
    sourceAccountId: 'aaaaaaaa-0000-4000-8000-000000000001', destinationAccountId: 'bbbbbbbb-0000-4000-8000-000000000001',
    amount: money('25.00', 'USD'), reference: 'Rent share',
  });
  const result = await client.postTransfer(body, pendingKey);
  if (result.kind === 'ok' || result.kind === 'problem') pendingKey = null;   // an answer: this transfer is settled
  sendStatus.textContent = result.kind === 'ok'
    ? `Sent ${format(result.value.transfer.amount)}.`
    : result.kind === 'problem' ? 'The transfer was refused.' : 'We could not confirm the transfer. Try again: it will not be sent twice.';
});
document.querySelector('#send').addEventListener('click', () => { send(); });
document.documentElement.dataset.ready = 'true';
