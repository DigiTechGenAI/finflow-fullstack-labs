-- FinFlow read queries, Chapter 8, as prepared statements: plain SQL, kept for this session only.
-- Run with:  \i queries.sql   then   execute statement_lines('a0000000-...', '2026-12-01', '2027-01-01');

-- Every customer with their number of accounts. A left join keeps customers who have none yet.
prepare customer_accounts as
select c.full_name, count(a.id) as accounts, string_agg(a.account_number, ', ' order by a.account_number) as numbers
from customer c
left join account a on a.customer_id = c.id
group by c.id, c.full_name
order by c.full_name;

-- One account's statement for [from, to): each line with the other side of its transfer and the balance after it.
-- The running balance is computed over the account's whole history, then filtered to the period,
-- so that the first line of a month starts from the right opening balance.
prepare statement_lines(uuid, timestamptz, timestamptz) as
with signed as (
    select e.id, e.transfer_id, e.created_at, e.direction, e.amount,
           case e.direction when 'CREDIT' then e.amount else -e.amount end as change
    from ledger_entry e
    where e.account_id = $1
), running as (
    select s.*,
           a.opening_balance + sum(s.change) over (order by s.created_at, s.id) as balance_after
    from signed s
    join account a on a.id = $1
)
select r.created_at, r.transfer_id, r.direction, r.amount, other.account_id as counterparty, r.balance_after
from running r
join ledger_entry other on other.transfer_id = r.transfer_id and other.account_id <> $1
where r.created_at >= $2 and r.created_at < $3
order by r.created_at, r.id;

-- Totals in and out for one account and period.
prepare month_totals(uuid, timestamptz, timestamptz) as
select direction, count(*) as entries, sum(amount) as total
from ledger_entry
where account_id = $1 and created_at >= $2 and created_at < $3
group by direction
order by direction;

-- History, newest first, one page at a time. Keyset paging: the next page starts after the last row seen,
-- identified by (created_at, id). The id breaks ties between entries with the same timestamp.
prepare history_first(uuid, int) as
select id, transfer_id, direction, amount, currency, created_at
from ledger_entry
where account_id = $1
order by created_at desc, id desc
limit $2;

prepare history_after(uuid, timestamptz, uuid, int) as
select id, transfer_id, direction, amount, currency, created_at
from ledger_entry
where account_id = $1 and (created_at, id) < ($2, $3)
order by created_at desc, id desc
limit $4;
