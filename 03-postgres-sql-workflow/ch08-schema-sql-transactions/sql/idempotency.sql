-- Duplicate transfer prevention (scenario 1), a preview of Chapter 13. The same statement as Chapter 13's
-- migration V2: each transfer records who asked for it and the client's key; the unique constraint is the guarantee.
-- NOT NULL without a default works only on an empty transfer table. A table with rows needs a backfill first.
alter table transfer
    add column initiated_by        uuid        not null references customer (id),
    add column idempotency_key     varchar(64) not null,
    add column request_fingerprint varchar(64) not null,
    add constraint uq_transfer_idempotency unique (initiated_by, idempotency_key);
