-- Fixture for EXPLAIN: 1,000 customers and accounts, 100,000 transfers, 200,000 ledger entries.
-- One account (number 1) takes part in about a fifth of the transfers, so that deep paging is visible.
-- setseed makes random() repeat the same sequence on every run. Balances are not updated: this data is for
-- query plans only, and is not meant to reconcile.
select setseed(0.42) \gset

insert into customer (id, full_name)
select ('c2000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid, 'Load-test customer ' || n
from generate_series(1, 1000) as n;

insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
select ('a2000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid,
       ('c2000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid,
       'FF00LOAD' || lpad(n::text, 4, '0'), 'USD', 'ACTIVE', 1000000.00, 1000000.00
from generate_series(1, 1000) as n;

create temporary table load_transfer as
select ('70200000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid as id,
       case when random() < 0.2 then 1 else 2 + floor(random() * 999)::int end as source_no,
       2 + floor(random() * 999)::int as destination_no,
       round((1 + random() * 500)::numeric, 2) as amount,
       timestamptz '2026-01-01T00:00:00Z' + n * interval '5 minutes' as at
from generate_series(1, 100000) as n;
update load_transfer set destination_no = case when destination_no = 1000 then 2 else destination_no + 1 end
where destination_no = source_no;

insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
select id, ('a2000000-0000-0000-0000-' || lpad(source_no::text, 12, '0'))::uuid,
       ('a2000000-0000-0000-0000-' || lpad(destination_no::text, 12, '0'))::uuid, amount, 'USD', 'COMPLETED', at
from load_transfer;

insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
select gen_random_uuid(), id, source_account_id, 'DEBIT', amount, currency, created_at from transfer
union all
select gen_random_uuid(), id, destination_account_id, 'CREDIT', amount, currency, created_at from transfer;

drop table load_transfer;
analyze;
