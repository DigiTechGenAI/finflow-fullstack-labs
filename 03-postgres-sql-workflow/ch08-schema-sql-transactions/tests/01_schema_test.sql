-- AC1: the five tables exist, with exact money types and named constraints.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql

select pg_temp.check(count(*) = 5, 'five tables: customer, account, transfer, ledger_entry, audit_event')
from information_schema.tables
where table_schema = 'public' and table_name in ('customer', 'account', 'transfer', 'ledger_entry', 'audit_event');

select pg_temp.check(count(*) = 4 and bool_and(data_type = 'numeric' and numeric_precision = 19 and numeric_scale = 4),
                     'every money column is numeric(19,4), never double precision')
from information_schema.columns
where table_schema = 'public'
  and (table_name, column_name) in (('account', 'opening_balance'), ('account', 'balance'),
                                    ('transfer', 'amount'), ('ledger_entry', 'amount'));

select pg_temp.check(count(*) = 8, 'the eight named check constraints exist')
from pg_constraint
where contype = 'c' and conname in ('ck_account_status', 'ck_account_opening_balance_non_negative',
      'ck_account_balance_non_negative', 'ck_transfer_amount_positive', 'ck_transfer_distinct_accounts',
      'ck_transfer_status', 'ck_ledger_direction', 'ck_ledger_amount_positive');

select pg_temp.check(count(*) = 5, 'five foreign keys: account->customer, transfer->account x2, ledger_entry->transfer, ->account')
from pg_constraint
where contype = 'f' and conrelid in ('account'::regclass, 'transfer'::regclass, 'ledger_entry'::regclass);

select pg_temp.check(count(*) = 3, 'indexes for the history query, the counterparty lookup and customer accounts')
from pg_indexes
where schemaname = 'public' and indexname in ('ix_ledger_account_created', 'ix_ledger_transfer', 'ix_account_customer');
