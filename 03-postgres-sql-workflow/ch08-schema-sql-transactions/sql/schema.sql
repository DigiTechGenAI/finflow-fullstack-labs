-- FinFlow schema, Chapter 8. Educational simulation only.
-- The same tables, columns and constraint names as Chapter 12's Flyway migration V1, plus Chapter 16's
-- audit_event, so that later chapters build on this design rather than replace it.
-- The ledger is the source of truth; account.balance is a running total kept in step with it in the same transaction.
create table customer (
    id               uuid         primary key,
    external_subject varchar(255) unique,
    full_name        varchar(200) not null,
    created_at       timestamptz  not null default now()
);

create table account (
    id              uuid          primary key,
    customer_id     uuid          not null references customer (id),
    account_number  varchar(34)   not null unique,
    currency        varchar(3)    not null,
    status          varchar(20)   not null,
    opening_balance numeric(19,4) not null,
    balance         numeric(19,4) not null,
    version         bigint        not null default 0,
    created_at      timestamptz   not null default now(),
    constraint ck_account_status      check (status in ('ACTIVE', 'FROZEN', 'CLOSED')),
    constraint ck_account_opening_balance_non_negative check (opening_balance >= 0),
    constraint ck_account_balance_non_negative check (balance >= 0)
);

create index ix_account_customer on account (customer_id);

create table transfer (
    id                     uuid          primary key,
    source_account_id      uuid          not null references account (id),
    destination_account_id uuid          not null references account (id),
    amount                 numeric(19,4) not null,
    currency               varchar(3)    not null,
    reference              varchar(140),
    status                 varchar(20)   not null,
    created_at             timestamptz   not null,
    constraint ck_transfer_amount_positive check (amount > 0),
    constraint ck_transfer_distinct_accounts check (source_account_id <> destination_account_id),
    constraint ck_transfer_status check (status in ('PENDING', 'COMPLETED', 'REJECTED', 'FAILED'))
);

create index ix_transfer_source_created on transfer (source_account_id, created_at desc);

create table ledger_entry (
    id          uuid          primary key,
    transfer_id uuid          not null references transfer (id),
    account_id  uuid          not null references account (id),
    direction   varchar(6)    not null,
    amount      numeric(19,4) not null,
    currency    varchar(3)    not null,
    created_at  timestamptz   not null,
    constraint ck_ledger_direction check (direction in ('DEBIT', 'CREDIT')),
    constraint ck_ledger_amount_positive check (amount > 0)
);

-- Serves "history of one account, newest first" and its keyset predicate (created_at, id).
create index ix_ledger_account_created on ledger_entry (account_id, created_at desc, id desc);
-- Serves "the other side of this transfer" (counterparty lookup) and the FK.
create index ix_ledger_transfer on ledger_entry (transfer_id);

-- Who did what to which record, when, with what result. Append-only (Chapter 16 adds a trigger that enforces it).
create table audit_event (
    id             uuid         primary key,
    occurred_at    timestamptz  not null,
    actor          varchar(255) not null,
    action         varchar(50)  not null,
    target_type    varchar(30)  not null,
    target_id      varchar(64)  not null,
    outcome        varchar(20)  not null,
    correlation_id varchar(64),
    metadata       jsonb        not null default '{}'::jsonb,
    constraint ck_audit_outcome check (outcome in ('SUCCEEDED', 'DENIED', 'NO_CHANGE'))
);

create index ix_audit_event_time   on audit_event (occurred_at desc, id desc);
create index ix_audit_event_target on audit_event (target_id, occurred_at desc, id desc);
