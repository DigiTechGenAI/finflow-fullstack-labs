-- Reconciliation (scenario 6): rows that break the ledger's rules. An empty result means the books agree.
create view ledger_reconciliation as
-- 1. Every balance equals its opening balance plus credits minus debits.
select 'balance-mismatch' as problem, totals.id as subject,
       format('balance %s, but opening + credits - debits = %s', totals.balance, totals.expected) as detail
from (
    select a.id, a.balance,
           a.opening_balance + coalesce(sum(case e.direction when 'CREDIT' then e.amount else -e.amount end), 0)
               as expected
    from account a
    left join ledger_entry e on e.account_id = a.id
    group by a.id
) as totals
where totals.balance <> totals.expected
union all
-- 2. Every completed transfer has one debit on its source and one credit on its destination, of its amount.
select 'unbalanced-transfer', t.id,
       format('%s debit(s) on source, %s credit(s) on destination, %s entries in all',
              count(e.id) filter (where e.direction = 'DEBIT' and e.account_id = t.source_account_id),
              count(e.id) filter (where e.direction = 'CREDIT' and e.account_id = t.destination_account_id),
              count(e.id))
from transfer t
left join ledger_entry e on e.transfer_id = t.id
where t.status = 'COMPLETED'
group by t.id
having count(e.id) filter (where e.direction = 'DEBIT' and e.account_id = t.source_account_id
                               and e.amount = t.amount and e.currency = t.currency) <> 1
    or count(e.id) filter (where e.direction = 'CREDIT' and e.account_id = t.destination_account_id
                               and e.amount = t.amount and e.currency = t.currency) <> 1
    or count(e.id) <> 2
union all
-- 3. Every entry is in its account's currency.
select 'currency-mismatch', e.id, format('entry in %s on a %s account', e.currency, a.currency)
from ledger_entry e
join account a on a.id = e.account_id
where e.currency <> a.currency;
