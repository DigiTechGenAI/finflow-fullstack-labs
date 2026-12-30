-- Fixture: the customers and accounts of Chapter 7's statement test. Fictional people and accounts.
-- Balances are what seed.sql's transfers leave behind.
insert into customer (id, full_name) values
    ('c1000000-0000-0000-0000-000000000001', 'Asha Verma'),
    ('c1000000-0000-0000-0000-000000000002', 'Ben Carter'),
    ('c1000000-0000-0000-0000-000000000003', 'Cara Lindqvist'),
    ('c1000000-0000-0000-0000-000000000004', 'Dana Okafor');          -- no accounts yet

insert into account (id, customer_id, account_number, currency, status, opening_balance, balance) values
    ('a0000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000001', 'FF00ASHA0001', 'USD', 'ACTIVE', 100.00, 64.30),
    ('a0000000-0000-0000-0000-000000000002', 'c1000000-0000-0000-0000-000000000001', 'FF00ASHA0002', 'EUR', 'ACTIVE',  50.00, 50.00),
    ('b0000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000002', 'FF00BEN00001', 'USD', 'ACTIVE',  20.00, 23.90),
    ('c0000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000003', 'FF00CARA0001', 'USD', 'ACTIVE',  50.00, 81.80);

