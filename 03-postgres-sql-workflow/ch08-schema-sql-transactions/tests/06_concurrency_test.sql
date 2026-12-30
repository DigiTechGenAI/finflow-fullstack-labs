-- AC6, two sessions (scenario 2). This session is "A"; dblink opens session "B" in the same database.
-- The chapter walks through the same steps by hand in two terminals.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
\i /lab/tests/fixtures/seed.sql
create extension dblink;

insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
values ('d0000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000004', 'FF00DANA0001', 'USD', 'ACTIVE', 100.00, 100.00);
\set dana d0000000-0000-0000-0000-000000000001
select dblink_connect('b', 'dbname=ch08_test user=finflow application_name=ch08-b');

-- 1. The lost update, at the default isolation level (read committed). Both sessions read 100.00,
--    both compute 100.00 - 60.00 = 40.00 in the application, both write 40.00. Both succeed.
begin;
select balance as a_read from account where id = :'dana' \gset
select dblink_exec('b', $$begin;
                         update account set balance = 40.00 where id = 'd0000000-0000-0000-0000-000000000001';
                         commit;$$);
update account set balance = :a_read - 60.00 where id = :'dana';
commit;
select pg_temp.check(current_setting('transaction_isolation') = 'read committed' and balance = 40.00,
                     'lost update: two debits of 60.00 from 100.00 leave 40.00 under read committed')
from account where id = :'dana';

-- 2. Fix: an atomic, conditional update. The database computes the new balance from the current row,
--    and the second update re-checks its condition after the first commits.
update account set balance = 100.00 where id = :'dana';
begin;
update account set balance = balance - 60.00 where id = :'dana' and balance >= 60.00;
select dblink_send_query('b', $$update account set balance = balance - 60.00
                                where id = 'd0000000-0000-0000-0000-000000000001' and balance >= 60.00$$);
select pg_temp.check(pg_temp.await_lock_wait('ch08-b'), 'conditional update: B waits for A''s row lock');
commit;
select status as b_status from dblink_get_result('b') as r(status text) \gset
select count(*) from dblink_get_result('b') as r(status text);
select pg_temp.check(:'b_status' = 'UPDATE 0' and balance = 40.00,
                     'conditional update: B re-checks after A commits, updates no row, and 40.00 stays 40.00')
from account where id = :'dana';

-- 3. Fix: lock the row before reading it (select ... for update). B's read waits, then sees A's result.
update account set balance = 100.00 where id = :'dana';
begin;
select balance from account where id = :'dana' for update;
select dblink_send_query('b', $$select balance from account
                                where id = 'd0000000-0000-0000-0000-000000000001' for update$$);
select pg_temp.check(pg_temp.await_lock_wait('ch08-b'), 'select for update: B''s read waits for A''s lock');
update account set balance = balance - 60.00 where id = :'dana';
commit;
select balance as b_read from dblink_get_result('b') as r(balance numeric) \gset
select count(*) from dblink_get_result('b') as r(balance numeric);
select pg_temp.check(:b_read = 40.00, 'select for update: B reads 40.00, not the stale 100.00, so it can refuse');

-- 4. Fix: repeatable read. A's snapshot still says 100.00, so its update of a row changed since then fails
--    with SQLSTATE 40001, and the application retries the whole transaction.
update account set balance = 100.00 where id = :'dana';
begin isolation level repeatable read;
select balance from account where id = :'dana';
select dblink_exec('b', $$update account set balance = balance - 60.00
                          where id = 'd0000000-0000-0000-0000-000000000001'$$);
select pg_temp.expect_error($$update account set balance = balance - 60.00 where id = 'd0000000-0000-0000-0000-000000000001'$$,
                            '40001', null, 'repeatable read: the second writer fails with 40001 (could not serialize access)');
rollback;
begin isolation level repeatable read;
select pg_temp.check(balance = 40.00, 'repeatable read: the retry starts a new snapshot and sees 40.00')
from account where id = :'dana';
commit;

-- 5. The transfer script under contention. A holds Dana's row while debiting 60.00; B runs transfer.sql
--    in a separate psql process to move another 60.00. B must wait, then see 40.00 and refuse.
update account set balance = 100.00 where id = :'dana';
select dblink_disconnect('b');
begin;
update account set balance = balance - 60.00 where id = :'dana';
\! PGAPPNAME=ch08-b psql -X -q -v transfer_id=73000000-0000-0000-0000-000000000001 -v source=d0000000-0000-0000-0000-000000000001 -v destination=b0000000-0000-0000-0000-000000000001 -v amount=60.00 -f "$LAB_SQL/transfer.sql" > /tmp/ch08-b.out 2>&1 &
select pg_temp.check(pg_temp.await_lock_wait('ch08-b'), 'transfer.sql: B waits for the row A is changing');
commit;
select pg_temp.check(pg_temp.await_gone('ch08-b'), 'transfer.sql: B finishes once A commits');
\set b_output `cat /tmp/ch08-b.out`
select pg_temp.check(:'b_output' like '%refused: insufficient-funds%',
                     'transfer.sql: B sees the committed 40.00 and refuses with insufficient-funds');
select pg_temp.check(balance = 40.00 and not exists (select 1 from transfer where id = '73000000-0000-0000-0000-000000000001'),
                     'transfer.sql: 40.00 left and no second transfer: no money appeared or disappeared')
from account where id = :'dana';
