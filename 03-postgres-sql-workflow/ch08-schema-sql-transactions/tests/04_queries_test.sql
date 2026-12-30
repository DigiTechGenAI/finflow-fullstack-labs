-- AC4: joins, grouping, window functions and keyset paging.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
\i /lab/tests/fixtures/seed.sql
\i :lab/queries.sql

-- customer_accounts: a left join keeps Dana, who has no accounts yet.
create temporary table result as execute customer_accounts;
select pg_temp.check(array_agg(full_name || ':' || accounts order by full_name)
                     = array['Asha Verma:2', 'Ben Carter:1', 'Cara Lindqvist:1', 'Dana Okafor:0'],
                     'customer_accounts lists every customer, including one with no accounts')
from result;
drop table result;

-- statement_lines: December for Asha's USD account. The same lines and balances as Chapter 7's StatementBuilderTest.
create temporary table result as
execute statement_lines('a0000000-0000-0000-0000-000000000001', '2026-12-01T00:00:00Z', '2027-01-01T00:00:00Z');
select pg_temp.check(array_agg(direction || ' ' || amount::numeric(19,2) || ' ' || counterparty || ' ' || balance_after::numeric(19,2)
                               order by created_at)
                     = array['CREDIT 0.10 b0000000-0000-0000-0000-000000000001 90.10',
                             'DEBIT 25.00 c0000000-0000-0000-0000-000000000001 65.10',
                             'CREDIT 0.20 c0000000-0000-0000-0000-000000000001 65.30'],
                     'statement_lines: three December lines with counterparty and balance after, as in Chapter 7')
from result;
drop table result;

create temporary table result as
execute statement_lines('a0000000-0000-0000-0000-000000000001', '2026-10-01T00:00:00Z', '2026-11-01T00:00:00Z');
select pg_temp.check(count(*) = 0, 'statement_lines: a month with no entries has no lines') from result;
drop table result;

-- Two transfers at the same instant must still get two different running balances.
insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at) values
    ('70000000-0000-0000-0000-000000000011', 'b0000000-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000001', 1.00, 'USD', 'COMPLETED', '2027-01-02T10:00:00Z'),
    ('70000000-0000-0000-0000-000000000012', 'b0000000-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000001', 2.00, 'USD', 'COMPLETED', '2027-01-02T10:00:00Z');
insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at) values
    ('e0000000-0000-0000-0000-000000000011', '70000000-0000-0000-0000-000000000011', 'b0000000-0000-0000-0000-000000000001', 'DEBIT', 1.00, 'USD', '2027-01-02T10:00:00Z'),
    ('e0000000-0000-0000-0000-000000000012', '70000000-0000-0000-0000-000000000011', 'c0000000-0000-0000-0000-000000000001', 'CREDIT', 1.00, 'USD', '2027-01-02T10:00:00Z'),
    ('e0000000-0000-0000-0000-000000000013', '70000000-0000-0000-0000-000000000012', 'b0000000-0000-0000-0000-000000000001', 'DEBIT', 2.00, 'USD', '2027-01-02T10:00:00Z'),
    ('e0000000-0000-0000-0000-000000000014', '70000000-0000-0000-0000-000000000012', 'c0000000-0000-0000-0000-000000000001', 'CREDIT', 2.00, 'USD', '2027-01-02T10:00:00Z');
update account set balance = balance - 3.00 where account_number = 'FF00BEN00001';
update account set balance = balance + 3.00 where account_number = 'FF00CARA0001';

create temporary table result as
execute statement_lines('b0000000-0000-0000-0000-000000000001', '2027-01-02T00:00:00Z', '2027-01-03T00:00:00Z');
select pg_temp.check(array_agg(balance_after::numeric(19,2) order by created_at, amount) = array[22.90, 20.90],
                     'statement_lines: entries with the same timestamp get their own running balance (23.90 - 1.00, then - 2.00)')
from result;
drop table result;

-- month_totals: December for Asha.
create temporary table result as
execute month_totals('a0000000-0000-0000-0000-000000000001', '2026-12-01T00:00:00Z', '2027-01-01T00:00:00Z');
select pg_temp.check(array_agg(direction || ' ' || entries || ' ' || total::numeric(19,2) order by direction)
                     = array['CREDIT 2 0.30', 'DEBIT 1 25.00'], 'month_totals: in 0.30 from two entries, out 25.00')
from result;
drop table result;

-- Keyset paging: Ben has 6 entries; the newest two share a timestamp. Pages of one row put the page boundary
-- between them, so a cursor without the id tie-breaker would skip one.
\set account b0000000-0000-0000-0000-000000000001
\set page_size 1
create temporary table seen (page int, id uuid, created_at timestamptz);
create temporary table page as execute history_first(:'account', :page_size);
insert into seen select 1, id, created_at from page;
select id as last_id, created_at as last_created_at from page order by created_at, id limit 1 \gset
drop table page;
\set page_no 2
\i /lab/tests/fixtures/next-page.sql
\set page_no 3
\i /lab/tests/fixtures/next-page.sql
\set page_no 4
\i /lab/tests/fixtures/next-page.sql
\set page_no 5
\i /lab/tests/fixtures/next-page.sql
\set page_no 6
\i /lab/tests/fixtures/next-page.sql
\set page_no 7
\i /lab/tests/fixtures/next-page.sql

select pg_temp.check(count(*) = 6 and count(distinct id) = 6 and max(page) = 6,
                     'keyset paging visits each of the 6 entries once, then returns an empty page')
from seen;
select pg_temp.check(array_agg(id order by page) filter (where page <= 2)
                     = array['e0000000-0000-0000-0000-000000000013', 'e0000000-0000-0000-0000-000000000011']::uuid[],
                     'keyset paging: two entries with the same timestamp come in (created_at, id) descending order')
from seen;
