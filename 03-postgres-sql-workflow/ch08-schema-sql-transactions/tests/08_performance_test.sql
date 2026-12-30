-- AC5 (scenarios 4 and 9): query plans on 200,000 ledger entries. Plan shapes are checked; times are not.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
\i /lab/tests/fixtures/perf-seed.sql
\i :lab/queries.sql
\set hot a2000000-0000-0000-0000-000000000001

-- Returns the JSON plan of one statement, with actual row counts when analysed.
create function pg_temp.plan(statement text, analysed boolean default false) returns jsonb language plpgsql as $$
declare
    result jsonb;
begin
    execute format('explain (format json, analyze %s, costs off, timing off, buffers off) %s',
                   case when analysed then 'true' else 'false' end, statement)
        into result;
    return result;
end $$;

select pg_temp.check(count(*) = 200000, '200,000 ledger entries are loaded') from ledger_entry;

-- The history query uses the index and needs no sort: rows come out of the index in the order asked for.
select pg_temp.check(
    jsonb_path_exists(p, '$.** ? (@."Index Name" == "ix_ledger_account_created")')
        and not jsonb_path_exists(p, '$.** ? (@."Node Type" == "Sort")'),
    'history: Index Scan on ix_ledger_account_created, no Sort')
from pg_temp.plan(format($$select id, created_at from ledger_entry where account_id = %L
                           order by created_at desc, id desc limit 20$$, :'hot')) as p;

-- Without that index, the same query reads the whole table. Dropped inside a transaction, then put back.
begin;
drop index if exists ix_ledger_account_created;
select pg_temp.check(
    jsonb_path_exists(p, '$.** ? (@."Node Type" == "Seq Scan" && @."Relation Name" == "ledger_entry")'),
    'history without the index: Seq Scan on ledger_entry')
from pg_temp.plan(format($$select id, created_at from ledger_entry where account_id = %L
                           order by created_at desc, id desc limit 20$$, :'hot')) as p;
rollback;

-- OFFSET must produce and discard every row before the page; keyset starts at the cursor.
select count(*) as hot_entries from ledger_entry where account_id = :'hot' \gset
select created_at as cursor_at, id as cursor_id from ledger_entry where account_id = :'hot'
order by created_at desc, id desc offset 19000 limit 1 \gset
select pg_temp.check(
    (select max(rows::numeric) from jsonb_path_query(p, '$.**."Actual Rows"') as rows) >= 19020,
    format('OFFSET 19000: the plan handles at least 19,020 rows to return 20 (the account has %s entries)', :hot_entries))
from pg_temp.plan(format($$select id from ledger_entry where account_id = %L
                           order by created_at desc, id desc offset 19000 limit 20$$, :'hot'), true) as p;
select pg_temp.check(
    (select max(rows::numeric) from jsonb_path_query(p, '$.**."Actual Rows"') as rows) <= 20
        and jsonb_path_exists(p, '$.** ? (@."Index Name" == "ix_ledger_account_created")'),
    'keyset after the same row: no plan node handles more than the 20 rows of the page')
from pg_temp.plan(format($$select id from ledger_entry where account_id = %L and (created_at, id) < (%L, %L)
                           order by created_at desc, id desc limit 20$$, :'hot', :'cursor_at', :'cursor_id'), true) as p;

-- The counterparty lookup in statement_lines uses ix_ledger_transfer.
select pg_temp.check(
    jsonb_path_exists(p, '$.** ? (@."Index Name" == "ix_ledger_transfer")'),
    'counterparty lookup: Index Scan on ix_ledger_transfer')
from pg_temp.plan(format($$select account_id from ledger_entry where transfer_id = %L$$,
                         '70200000-0000-0000-0000-000000000042')) as p;
