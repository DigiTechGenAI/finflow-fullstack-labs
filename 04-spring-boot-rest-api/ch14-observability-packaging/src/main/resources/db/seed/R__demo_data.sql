-- Demo data for the 'local' profile only. Fictional people, fictional accounts.
-- Opening balances arrive from onboarding; every later change is a ledger entry.
-- A repeatable migration (R__) runs after every versioned one, so later chapters can add
-- V2, V3, ... to a database that already holds this data. Flyway re-runs it only when this
-- file changes, and "on conflict do nothing" makes a re-run harmless.

insert into customer (id, full_name) values
    ('11111111-1111-4111-8111-111111111111', 'Asha Verma'),
    ('22222222-2222-4222-8222-222222222222', 'Ben Carter')
on conflict (id) do nothing;

insert into account (id, customer_id, account_number, currency, status, opening_balance, balance) values
    ('aaaaaaaa-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', 'FF00ASHA0001', 'USD', 'ACTIVE', 5000.00, 5000.00),
    ('aaaaaaaa-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', 'FF00ASHA0002', 'EUR', 'ACTIVE', 1200.00, 1200.00),
    ('bbbbbbbb-0000-4000-8000-000000000001', '22222222-2222-4222-8222-222222222222', 'FF00BENC0001', 'USD', 'ACTIVE', 1000.00, 1000.00)
on conflict (id) do nothing;
