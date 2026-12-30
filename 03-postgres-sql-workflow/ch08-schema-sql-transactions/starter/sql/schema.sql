-- FinFlow schema, STARTER for Chapter 8. It runs, and it stores data. Then the tests show what it lets through.
create table customer (
    id               uuid         primary key,
    external_subject varchar(255) unique,
    full_name        varchar(200) not null,
    created_at       timestamptz  not null default now()
);

create table account (
    id              uuid             primary key,
    customer_id     uuid             not null,
    account_number  varchar(34)      not null unique,
    currency        varchar(3)       not null,
    status          varchar(20)      not null,
    opening_balance double precision not null,
    balance         double precision not null,
    version         bigint           not null default 0,
    created_at      timestamptz      not null default now()
);

create table transfer (
    id                     uuid             primary key,
    source_account_id      uuid             not null,
    destination_account_id uuid             not null,
    amount                 double precision not null,
    currency               varchar(3)       not null,
    reference              varchar(140),
    status                 varchar(20)      not null,
    created_at             timestamptz      not null
);

create table ledger_entry (
    id          uuid             primary key,
    transfer_id uuid             not null,
    account_id  uuid             not null,
    direction   varchar(6)       not null,
    amount      double precision not null,
    currency    varchar(3)       not null,
    created_at  timestamptz      not null
);

create index ix_ledger_transfer on ledger_entry (transfer_id);

create table audit_event (
    id             uuid         primary key,
    occurred_at    timestamptz  not null,
    actor          varchar(255) not null,
    action         varchar(50)  not null,
    target_type    varchar(30)  not null,
    target_id      varchar(64)  not null,
    outcome        varchar(20)  not null,
    correlation_id varchar(64),
    metadata       jsonb        not null default '{}'::jsonb
);
