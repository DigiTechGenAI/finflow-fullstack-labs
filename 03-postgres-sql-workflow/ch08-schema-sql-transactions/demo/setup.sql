-- Prepares the database "finflow" for the two-terminal walkthrough in section 8.5.5. Run once, from either terminal:
--   \i /lab/demo/setup.sql
-- It drops and recreates FinFlow's tables, so run it only in this lab's container.
set client_min_messages = warning;
drop view if exists ledger_reconciliation;
drop table if exists audit_event, ledger_entry, transfer, account, customer cascade;
\i /lab/sql/schema.sql
\i /lab/tests/fixtures/seed.sql
\i /lab/sql/reconciliation.sql
insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
values ('d0000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000004', 'FF00DANA0001', 'USD', 'ACTIVE', 100.00, 100.00);
\echo Ready: FF00DANA0001 holds 100.00. Run this file again to start over.
