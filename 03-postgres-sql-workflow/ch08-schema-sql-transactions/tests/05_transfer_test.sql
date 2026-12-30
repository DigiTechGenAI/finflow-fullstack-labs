-- AC6, one session: the transfer script moves money in one transaction, and a refusal leaves no trace.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
\i /lab/tests/fixtures/seed.sql
\i :lab/reconciliation.sql
\set asha_usd a0000000-0000-0000-0000-000000000001
\set asha_eur a0000000-0000-0000-0000-000000000002
\set ben_usd  b0000000-0000-0000-0000-000000000001

\set transfer_id 72000000-0000-0000-0000-000000000001
\set source :asha_usd
\set destination :ben_usd
\set amount 25.00
\i :lab/transfer.sql
select pg_temp.check(
    (select balance from account where id = :'asha_usd') = 39.30 and (select balance from account where id = :'ben_usd') = 48.90,
    'a completed transfer moves 25.00 from Asha (64.30 -> 39.30) to Ben (23.90 -> 48.90)');
select pg_temp.check(count(*) = 2 and count(*) filter (where direction = 'DEBIT' and account_id = :'asha_usd') = 1,
                     'a completed transfer writes one debit and one credit')
from ledger_entry where transfer_id = :'transfer_id';
select pg_temp.check(not exists (select 1 from ledger_reconciliation), 'the books reconcile after the transfer');

-- Refusals: each leaves balances, transfers and entries exactly as they were.
create temporary table before as
select (select sum(balance) from account) as balances, (select count(*) from transfer) as transfers,
       (select count(*) from ledger_entry) as entries;

\set transfer_id 72000000-0000-0000-0000-000000000002
\set amount 1000.00
\i :lab/transfer.sql
select pg_temp.check(:'refusal' = 'insufficient-funds', 'more than the balance is refused: insufficient-funds');

\set transfer_id 72000000-0000-0000-0000-000000000003
\set destination :asha_eur
\set amount 5.00
\i :lab/transfer.sql
select pg_temp.check(:'refusal' = 'currency-mismatch', 'USD to EUR is refused: currency-mismatch');

\set transfer_id 72000000-0000-0000-0000-000000000004
\set destination :asha_usd
\i :lab/transfer.sql
select pg_temp.check(:'refusal' = 'same-account-transfer', 'to the same account is refused: same-account-transfer');

\set transfer_id 72000000-0000-0000-0000-000000000005
\set destination e0000000-0000-0000-0000-000000000009
\i :lab/transfer.sql
select pg_temp.check(:'refusal' = 'account-not-found', 'to an unknown account is refused: account-not-found');

update account set status = 'FROZEN' where id = :'ben_usd';
\set transfer_id 72000000-0000-0000-0000-000000000006
\set destination :ben_usd
\i :lab/transfer.sql
select pg_temp.check(:'refusal' = 'account-not-active', 'to a frozen account is refused: account-not-active');
update account set status = 'ACTIVE' where id = :'ben_usd';

\set transfer_id 72000000-0000-0000-0000-000000000007
\set amount 0.00
\i :lab/transfer.sql
select pg_temp.check(:'refusal' = 'invalid-amount', 'zero is refused: invalid-amount');

select pg_temp.check(
    (select sum(balance) from account) = b.balances and (select count(*) from transfer) = b.transfers
        and (select count(*) from ledger_entry) = b.entries,
    'six refusals changed no balance and wrote no transfer or entry')
from before b;
select pg_temp.check(not exists (select 1 from pg_locks where locktype = 'transactionid' and pid = pg_backend_pid()),
                     'no transaction is left open after a refusal');
