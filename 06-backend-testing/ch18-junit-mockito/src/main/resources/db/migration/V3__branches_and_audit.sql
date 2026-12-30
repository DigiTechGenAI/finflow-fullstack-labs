-- Chapter 16: branch scope for tellers, and the audit trail. Educational simulation only.

-- 1. Every customer belongs to one branch; a teller may see only the customers of their branches.
--    Expand, backfill, contract in one migration: safe here because the table is small and the
--    statements run in one transaction. A large production table would split these steps.
alter table customer add column branch_code varchar(20);
-- Existing customers get a placeholder that no teller is assigned to: visible to nobody until
-- someone assigns them on purpose. Guessing a real branch would grant access by accident.
update customer set branch_code = 'UNASSIGNED' where branch_code is null;
alter table customer alter column branch_code set not null;
create index ix_customer_branch on customer (branch_code);

-- 2. Who did what to which record, when, with what result. Append-only.
create table audit_event (
    id             uuid         primary key,
    occurred_at    timestamptz  not null,
    actor          varchar(255) not null,  -- identity-provider subject, or 'system'
    action         varchar(50)  not null,
    target_type    varchar(30)  not null,
    target_id      varchar(64)  not null,
    outcome        varchar(20)  not null,
    correlation_id varchar(64),            -- the request's trace ID
    metadata       jsonb        not null default '{}'::jsonb,  -- no personal data, no secrets
    constraint ck_audit_outcome check (outcome in ('SUCCEEDED', 'DENIED', 'NO_CHANGE'))
);

create index ix_audit_event_time   on audit_event (occurred_at desc, id desc);
create index ix_audit_event_target on audit_event (target_id, occurred_at desc, id desc);
create index ix_audit_event_actor  on audit_event (actor, occurred_at desc, id desc);

-- Append-only, enforced by the database and not only by the absence of an UPDATE in the code.
-- In production, also grant the application's database user INSERT and SELECT only on this table.
create function audit_event_is_append_only() returns trigger
    language plpgsql as $$
begin
    raise exception 'audit_event is append-only: % is not allowed', tg_op;
end;
$$;

create trigger audit_event_append_only
    before update or delete on audit_event
    for each row execute function audit_event_is_append_only();
