-- Demo data for the finflow command-line tool, loaded only by "finflow migrate --seed". Fictional people,
-- fictional accounts: FinFlow is an educational simulation. The same rows as Chapter 12's local profile.
-- A repeatable migration (R__) runs after every versioned one, and again only when this file changes.
-- Fixed IDs and "on conflict do nothing" make every run produce the same data, and a re-run harmless.

insert into customer (id, full_name) values
    ('11111111-1111-4111-8111-111111111111', 'Asha Verma'),
    ('22222222-2222-4222-8222-222222222222', 'Ben Carter')
on conflict (id) do nothing;

insert into account (id, customer_id, account_number, currency, status, opening_balance, balance) values
    ('aaaaaaaa-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', 'FF00ASHA0001', 'USD', 'ACTIVE', 5000.00, 5000.00),
    ('aaaaaaaa-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', 'FF00ASHA0002', 'EUR', 'ACTIVE', 1200.00, 1200.00),
    ('bbbbbbbb-0000-4000-8000-000000000001', '22222222-2222-4222-8222-222222222222', 'FF00BENC0001', 'USD', 'ACTIVE', 1000.00, 1000.00)
on conflict (id) do nothing;
