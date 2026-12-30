-- Demo data for the 'local' profile only. Fictional people, fictional accounts.
-- Opening balances arrive from onboarding; every later change is a ledger entry.
-- A repeatable migration (R__) runs after every versioned one, so later chapters can add
-- V2, V3, ... to a database that already holds this data. Flyway re-runs it only when this
-- file changes, and "on conflict do nothing" makes a re-run harmless.

insert into customer (id, full_name, branch_code) values
    ('11111111-1111-4111-8111-111111111111', 'Asha Verma', 'BR-EAST'),
    ('22222222-2222-4222-8222-222222222222', 'Ben Carter', 'BR-WEST')
on conflict (id) do nothing;

insert into account (id, customer_id, account_number, currency, status, opening_balance, balance) values
    ('aaaaaaaa-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', 'FF00ASHA0001', 'USD', 'ACTIVE', 5000.00, 5000.00),
    ('aaaaaaaa-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', 'FF00ASHA0002', 'EUR', 'ACTIVE', 1200.00, 1200.00),
    ('bbbbbbbb-0000-4000-8000-000000000001', '22222222-2222-4222-8222-222222222222', 'FF00BENC0001', 'USD', 'ACTIVE', 1000.00, 1000.00)
on conflict (id) do nothing;

-- Chapter 15: link the demo customers to their Keycloak users (the token's "sub" claim).
-- The IDs are fixed in keycloak/finflow-realm.json. They differ from the customer IDs on purpose:
-- the identity provider and FinFlow each own their own identifiers. Nora has a Keycloak user
-- with the CUSTOMER role but no FinFlow customer, which the lab uses to show a 403.
update customer set external_subject = '5d2c6a8e-3f41-4b7a-9c1e-7a0f2b8d4e61'
    where id = '11111111-1111-4111-8111-111111111111' and external_subject is null;
update customer set external_subject = '8b7e1f30-2c9d-4e5a-b6f4-1d3a9c0e7b52'
    where id = '22222222-2222-4222-8222-222222222222' and external_subject is null;

-- Chapter 16: branches. A database that already held the demo customers got the placeholder
-- 'UNASSIGNED' from V3; assign them here. Tina (teller, Keycloak group /branches/BR-EAST) can
-- then serve Asha but not Ben.
update customer set branch_code = 'BR-EAST'
    where id = '11111111-1111-4111-8111-111111111111' and branch_code = 'UNASSIGNED';
update customer set branch_code = 'BR-WEST'
    where id = '22222222-2222-4222-8222-222222222222' and branch_code = 'UNASSIGNED';
