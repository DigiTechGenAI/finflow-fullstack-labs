-- Test helpers, created in pg_temp so that they vanish with the session.
-- check(...) and expect_error(...) print PASS or FAIL and carry on, like assertions that do not stop the file.
\set QUIET on
set client_min_messages = notice;

create function pg_temp.check(ok boolean, name text) returns void language plpgsql as $$
begin
    if ok is true then
        raise notice 'PASS: %', name;
    else
        raise notice 'FAIL: %', name;
    end if;
end $$;

-- Runs one statement that must fail with the given SQLSTATE and, when given, the named constraint.
-- Runs in a subtransaction, so a statement that unexpectedly succeeds is rolled back too.
create function pg_temp.expect_error(statement text, expected_state text, expected_constraint text, name text)
returns void language plpgsql as $$
declare
    state text;
    constraint_name text;
begin
    begin
        execute statement;
        raise exception using errcode = 'P0099';   -- reached only when no error occurred
    exception
        when sqlstate 'P0099' then
            raise notice 'FAIL: % (no error was raised)', name;
            return;
        when others then
            get stacked diagnostics state = returned_sqlstate, constraint_name = constraint_name;
    end;
    if state = expected_state and (expected_constraint is null or constraint_name = expected_constraint) then
        raise notice 'PASS: %', name;
    else
        raise notice 'FAIL: % (got % %)', name, state, coalesce(constraint_name, '');
    end if;
end $$;

-- Waits until a session with the given application name is blocked on a lock (or gone, for stop_waiting).
create function pg_temp.await_lock_wait(app text) returns boolean language plpgsql as $$
begin
    for attempt in 1..200 loop
        perform pg_stat_clear_snapshot();
        if exists (select 1 from pg_stat_activity where application_name = app and wait_event_type = 'Lock') then
            return true;
        end if;
        perform pg_sleep(0.05);
    end loop;
    return false;
end $$;

create function pg_temp.await_gone(app text) returns boolean language plpgsql as $$
begin
    for attempt in 1..200 loop
        perform pg_stat_clear_snapshot();
        if not exists (select 1 from pg_stat_activity where application_name = app) then
            return true;
        end if;
        perform pg_sleep(0.05);
    end loop;
    return false;
end $$;
\set QUIET off
