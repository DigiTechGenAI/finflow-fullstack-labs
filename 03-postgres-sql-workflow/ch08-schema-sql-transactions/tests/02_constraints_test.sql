-- AC2: the database refuses each broken rule, naming the constraint that refused it.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
\i /lab/tests/fixtures/seed.sql

-- 23514 check_violation, 23503 foreign_key_violation, 23505 unique_violation, 23502 not_null_violation
select pg_temp.expect_error(
    $$update account set balance = -0.01 where account_number = 'FF00BEN00001'$$,
    '23514', 'ck_account_balance_non_negative', 'a balance cannot go below zero');
select pg_temp.expect_error(
    $$update account set status = 'SUSPENDED' where account_number = 'FF00BEN00001'$$,
    '23514', 'ck_account_status', 'an account status must be ACTIVE, FROZEN or CLOSED');
select pg_temp.expect_error(
    $$insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
      values (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001',
              0.00, 'USD', 'COMPLETED', now())$$,
    '23514', 'ck_transfer_amount_positive', 'a transfer amount must be greater than zero');
select pg_temp.expect_error(
    $$insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
      values (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001',
              5.00, 'USD', 'COMPLETED', now())$$,
    '23514', 'ck_transfer_distinct_accounts', 'a transfer needs two different accounts');
select pg_temp.expect_error(
    $$insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
      values (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001',
              5.00, 'USD', 'DONE', now())$$,
    '23514', 'ck_transfer_status', 'a transfer status must be one of the four known values');
select pg_temp.expect_error(
    $$insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
      values (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', 'e0000000-0000-0000-0000-000000000009',
              5.00, 'USD', 'COMPLETED', now())$$,
    '23503', 'transfer_destination_account_id_fkey', 'a transfer cannot name an account that does not exist');
select pg_temp.expect_error(
    $$insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
      values (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000009', 'FF00NOBODY01', 'USD', 'ACTIVE', 0, 0)$$,
    '23503', 'account_customer_id_fkey', 'an account belongs to a customer that exists');
select pg_temp.expect_error(
    $$insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
      values (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000009', 'a0000000-0000-0000-0000-000000000001',
              'DEBIT', 5.00, 'USD', now())$$,
    '23503', 'ledger_entry_transfer_id_fkey', 'a ledger entry belongs to a transfer that exists');
select pg_temp.expect_error(
    $$insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
      values (gen_random_uuid(), '70000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001',
              'REFUND', 5.00, 'USD', now())$$,
    '23514', 'ck_ledger_direction', 'a ledger entry is a DEBIT or a CREDIT');
select pg_temp.expect_error(
    $$insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
      values (gen_random_uuid(), '70000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001',
              'DEBIT', -5.00, 'USD', now())$$,
    '23514', 'ck_ledger_amount_positive', 'a ledger amount is positive; the direction carries the sign');
select pg_temp.expect_error(
    $$insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
      values (gen_random_uuid(), 'c1000000-0000-0000-0000-000000000004', 'FF00ASHA0001', 'USD', 'ACTIVE', 0, 0)$$,
    '23505', 'account_account_number_key', 'an account number is unique');
select pg_temp.expect_error(
    $$delete from account where account_number = 'FF00BEN00001'$$,
    '23503', 'transfer_source_account_id_fkey', 'an account with transfers cannot be deleted');
select pg_temp.expect_error(
    $$insert into customer (id, full_name) values (gen_random_uuid(), null)$$,
    '23502', null, 'a customer has a name');
