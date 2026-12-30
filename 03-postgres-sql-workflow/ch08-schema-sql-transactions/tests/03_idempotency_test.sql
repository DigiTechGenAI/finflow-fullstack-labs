-- AC3 (scenario 1): the same request sent twice creates one transfer. A preview of Chapter 13.
\i /lab/tests/fixtures/check.sql
\i :lab/schema.sql
-- On an empty transfer table, as in Chapter 13. With the seed loaded first, NOT NULL would refuse the change:
select pg_temp.expect_error(
    $$insert into customer (id, full_name) values ('c1000000-0000-0000-0000-0000000000ff', 'Placeholder');
      insert into account values ('af000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-0000000000ff',
          'FF00TEMP0001', 'USD', 'ACTIVE', 10, 10);
      insert into account values ('af000000-0000-0000-0000-000000000002', 'c1000000-0000-0000-0000-0000000000ff',
          'FF00TEMP0002', 'USD', 'ACTIVE', 10, 10);
      insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
          values (gen_random_uuid(), 'af000000-0000-0000-0000-000000000001', 'af000000-0000-0000-0000-000000000002',
                  1.00, 'USD', 'COMPLETED', now());
      alter table transfer add column idempotency_key varchar(64) not null$$,
    '23502', null, 'adding a NOT NULL column to a table with rows fails without a backfill');
\i :lab/idempotency.sql
\i /lab/tests/fixtures/seed-accounts.sql

prepare request(uuid, uuid, text) as
insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at,
                      initiated_by, idempotency_key, request_fingerprint)
values ($1, 'a0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001', 25.00, 'USD',
        'COMPLETED', now(), $2, $3, 'sha256-of-the-request-body');

execute request('71000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000001', 'key-2026-12-18-001');
select pg_temp.expect_error(
    $$execute request('71000000-0000-0000-0000-000000000002', 'c1000000-0000-0000-0000-000000000001', 'key-2026-12-18-001')$$,
    '23505', 'uq_transfer_idempotency', 'a retry with the same key is refused by the unique constraint');
execute request('71000000-0000-0000-0000-000000000003', 'c1000000-0000-0000-0000-000000000002', 'key-2026-12-18-001');
select pg_temp.check(count(*) = 2, 'the same key from another customer is a different request')
from transfer where idempotency_key = 'key-2026-12-18-001';
