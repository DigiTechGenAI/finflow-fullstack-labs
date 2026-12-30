package com.digitechgenai.finflow.ledger.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Checks the two invariants that make the ledger the source of truth. Both queries should always
 * return nothing. Run them in tests after every concurrency scenario, and in operations as a
 * scheduled check; a row here means a defect, not a customer error.
 */
@Component
public class LedgerReconciliation {

    private final JdbcClient jdbc;

    public LedgerReconciliation(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Accounts whose running balance differs from opening balance + credits - debits. */
    public List<BalanceMismatch> findBalanceMismatches() {
        return jdbc.sql("""
                select a.id as account_id,
                       a.balance as balance,
                       a.opening_balance + coalesce(sum(case e.direction when 'CREDIT' then e.amount
                                                                         else -e.amount end), 0) as ledger_balance
                from account a
                left join ledger_entry e on e.account_id = a.id
                group by a.id, a.balance, a.opening_balance
                having a.balance <> a.opening_balance + coalesce(sum(case e.direction when 'CREDIT' then e.amount
                                                                                      else -e.amount end), 0)
                order by a.id
                """)
                .query(BalanceMismatch.class)
                .list();
    }

    /** Transfers whose entries are not exactly one DEBIT and one CREDIT of the same amount. */
    public List<UUID> findUnbalancedTransfers() {
        return jdbc.sql("""
                select t.id
                from transfer t
                left join ledger_entry e on e.transfer_id = t.id
                group by t.id
                having count(e.id) <> 2
                    or count(*) filter (where e.direction = 'DEBIT') <> 1
                    or coalesce(sum(case e.direction when 'DEBIT' then e.amount else -e.amount end), 0) <> 0
                order by t.id
                """)
                .query(UUID.class)
                .list();
    }

    public record BalanceMismatch(UUID accountId, BigDecimal balance, BigDecimal ledgerBalance) {
    }
}
