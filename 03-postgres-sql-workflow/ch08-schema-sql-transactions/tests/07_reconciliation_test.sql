-- AC7 (scenario 6): the reconciliation view is empty for consistent books and names each kind of damage.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
\i /lab/tests/fixtures/seed.sql
\i :lab/reconciliation.sql

select pg_temp.check(not exists (select 1 from ledger_reconciliation), 'the seeded books reconcile');

-- Each damage is made and checked inside a savepoint, then undone.
begin;
savepoint damage;
update account set balance = balance + 0.01 where account_number = 'FF00CARA0001';
select pg_temp.check(array_agg(problem) = array['balance-mismatch'] and bool_and(subject = 'c0000000-0000-0000-0000-000000000001'),
                     'a balance changed without a ledger entry is reported as balance-mismatch')
from ledger_reconciliation;
rollback to savepoint damage;

delete from ledger_entry where transfer_id = '70000000-0000-0000-0000-000000000004' and direction = 'CREDIT';
select pg_temp.check(count(*) filter (where problem = 'unbalanced-transfer' and subject = '70000000-0000-0000-0000-000000000004') = 1
                     and count(*) filter (where problem = 'balance-mismatch') = 1,
                     'a transfer missing its credit is reported, and so is the balance it no longer explains')
from ledger_reconciliation;
rollback to savepoint damage;

update ledger_entry set amount = 24.99 where transfer_id = '70000000-0000-0000-0000-000000000004' and direction = 'DEBIT';
update account set balance = balance + 0.01 where account_number = 'FF00ASHA0001';
select pg_temp.check(array_agg(problem) = array['unbalanced-transfer'],
                     'a debit of the wrong amount is reported even when the balance was adjusted to match it')
from ledger_reconciliation;
rollback to savepoint damage;

update ledger_entry set currency = 'EUR' where transfer_id = '70000000-0000-0000-0000-000000000003' and direction = 'CREDIT';
select pg_temp.check(count(*) filter (where problem = 'currency-mismatch') = 1,
                     'an entry in another currency than its account is reported as currency-mismatch')
from ledger_reconciliation;
rollback;
