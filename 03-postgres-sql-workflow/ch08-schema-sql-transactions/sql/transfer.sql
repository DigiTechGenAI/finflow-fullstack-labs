-- Moves money between two accounts in one transaction. Educational simulation only.
-- Usage: psql -v transfer_id=<uuid> -v source=<uuid> -v destination=<uuid> -v amount=25.00 -f transfer.sql
\set ON_ERROR_STOP on
begin;

-- 1. Lock both accounts, always in id order, so that two opposite transfers queue instead of deadlocking.
select count(*) as locked_accounts
from (select id from account where id in (:'source', :'destination') order by id for update) as locked \gset

-- 2. Check the rules while holding the locks: no one can change these rows until this transaction ends.
select case
           when :amount <= 0 then 'invalid-amount'
           when :'source' = :'destination' then 'same-account-transfer'
           when count(*) < 2 then 'account-not-found'
           when bool_or(status <> 'ACTIVE') then 'account-not-active'
           when count(distinct currency) > 1 then 'currency-mismatch'
           when min(balance) filter (where id = :'source') < :amount then 'insufficient-funds'
           else 'none'
       end as refusal,
       min(currency) as currency
from account
where id in (:'source', :'destination') \gset

select :'refusal' = 'none' as allowed \gset
\if :allowed
    -- 3. Record the transfer and both ledger entries, and move the running balances, in the same transaction.
    insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
    values (:'transfer_id', :'source', :'destination', :amount, :'currency', 'COMPLETED', now());

    insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
    values (gen_random_uuid(), :'transfer_id', :'source', 'DEBIT', :amount, :'currency', now()),
           (gen_random_uuid(), :'transfer_id', :'destination', 'CREDIT', :amount, :'currency', now());

    update account set balance = balance - :amount where id = :'source';
    update account set balance = balance + :amount where id = :'destination';
    commit;
    \echo transfer :transfer_id completed
\else
    rollback;
    \echo transfer :transfer_id refused: :refusal
\endif
