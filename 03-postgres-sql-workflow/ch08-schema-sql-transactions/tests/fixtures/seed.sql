-- Fixture: the accounts and transfers of Chapter 7's statement test, so that the numbers can be compared.
\ir seed-accounts.sql

-- transfer id, from, to, amount, time
create temporary table seed_transfer (id uuid, source uuid, destination uuid, amount numeric(19,4), at timestamptz);
insert into seed_transfer values
    ('70000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001', 10.00, '2026-11-30T23:59:59Z'),
    ('70000000-0000-0000-0000-000000000002', 'b0000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001',  0.10, '2026-12-01T00:00:00Z'),
    ('70000000-0000-0000-0000-000000000003', 'b0000000-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000001',  7.00, '2026-12-05T09:00:00Z'),
    ('70000000-0000-0000-0000-000000000004', 'a0000000-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000001', 25.00, '2026-12-15T09:30:00Z'),
    ('70000000-0000-0000-0000-000000000005', 'c0000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001',  0.20, '2026-12-31T23:59:59Z'),
    ('70000000-0000-0000-0000-000000000006', 'a0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001',  1.00, '2027-01-01T00:00:00Z');

insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
select id, source, destination, amount, 'USD', 'COMPLETED', at from seed_transfer;

insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
select gen_random_uuid(), id, source, 'DEBIT', amount, 'USD', at from seed_transfer
union all
select gen_random_uuid(), id, destination, 'CREDIT', amount, 'USD', at from seed_transfer;

drop table seed_transfer;
