-- Chapter 13: idempotent transfers. Each transfer records who asked for it, the client's
-- Idempotency-Key and a fingerprint of the request; the unique constraint is the guarantee.
-- NOT NULL without a default is safe only because no FinFlow database has transfer rows yet
-- (Chapter 12 has no transfer endpoint). A table with rows would need a backfill step first.
alter table transfer
    add column initiated_by        uuid        not null references customer (id),
    add column idempotency_key     varchar(64) not null,
    add column request_fingerprint varchar(64) not null,
    add constraint uq_transfer_idempotency unique (initiated_by, idempotency_key);
