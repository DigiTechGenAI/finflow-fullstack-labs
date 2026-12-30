package com.digitechgenai.finflow.ledger.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.digitechgenai.finflow.ledger.application.AccountTransaction;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    /**
     * First page of an account's history, newest first. One statement: the counterparty comes from
     * the other entry of the same transfer, joined in the database rather than looked up per row.
     */
    @Query("""
            select new com.digitechgenai.finflow.ledger.application.AccountTransaction(
                       e.id, e.transferId, e.direction, e.amount, e.currencyCode, e.createdAt, other.accountId)
            from LedgerEntry e
            join LedgerEntry other on other.transferId = e.transferId and other.id <> e.id
            where e.accountId = :accountId
            order by e.createdAt desc, e.id desc
            """)
    List<AccountTransaction> findHistory(@Param("accountId") UUID accountId, Limit limit);

    /**
     * Next page: rows strictly "older" than the cursor. The pair (createdAt, id) is unique, so no
     * row is skipped or repeated. Written as a row-value comparison so that PostgreSQL can use it as
     * an index condition on ix_ledger_account_created; the equivalent OR form is only a filter.
     */
    @Query("""
            select new com.digitechgenai.finflow.ledger.application.AccountTransaction(
                       e.id, e.transferId, e.direction, e.amount, e.currencyCode, e.createdAt, other.accountId)
            from LedgerEntry e
            join LedgerEntry other on other.transferId = e.transferId and other.id <> e.id
            where e.accountId = :accountId
              and (e.createdAt, e.id) < (:createdAt, :entryId)
            order by e.createdAt desc, e.id desc
            """)
    List<AccountTransaction> findHistoryBefore(@Param("accountId") UUID accountId,
            @Param("createdAt") Instant createdAt, @Param("entryId") UUID entryId, Limit limit);
}
