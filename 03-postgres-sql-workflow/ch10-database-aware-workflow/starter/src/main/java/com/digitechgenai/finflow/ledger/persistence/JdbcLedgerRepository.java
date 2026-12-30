package com.digitechgenai.finflow.ledger.persistence;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.shared.money.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Transfers and ledger entries in PostgreSQL. Like the account repository, it never begins or ends a transaction. */
public final class JdbcLedgerRepository {

    /** One line of an account statement. */
    public record StatementLine(UUID entryId, UUID transferId, EntryDirection direction, Money amount, Instant at) {
    }

    /** A page of statement lines, newest first. {@code nextBefore} is the cursor for the next page, if there is one. */
    public record StatementPage(List<StatementLine> lines, Optional<UUID> nextBefore) {
    }

    /** Something the reconciliation found wrong. {@code problem} is a stable code; {@code detail} explains it. */
    public record ReconciliationProblem(String problem, UUID subject, String detail) {
    }

    public void insertCompletedTransfer(Connection connection, UUID transferId, AccountId source,
                                        AccountId destination, Money amount, Instant at) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at)
                values (?, ?, ?, ?, ?, 'COMPLETED', ?)""")) {
            statement.setObject(1, transferId);
            statement.setObject(2, source.value());
            statement.setObject(3, destination.value());
            statement.setBigDecimal(4, amount.amount());
            statement.setString(5, amount.currency().getCurrencyCode());
            statement.setObject(6, OffsetDateTime.ofInstant(at, ZoneOffset.UTC));
            statement.executeUpdate();
        }
    }

    public void insertEntry(Connection connection, UUID transferId, AccountId account, EntryDirection direction,
                            Money amount, Instant at) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
                values (?, ?, ?, ?, ?, ?, ?)""")) {
            statement.setObject(1, UUID.randomUUID());
            statement.setObject(2, transferId);
            statement.setObject(3, account.value());
            statement.setString(4, direction.name());
            statement.setBigDecimal(5, amount.amount());
            statement.setString(6, amount.currency().getCurrencyCode());
            statement.setObject(7, OffsetDateTime.ofInstant(at, ZoneOffset.UTC));
            statement.executeUpdate();
        }
    }

    /**
     * Newest entries first, {@code limit} at a time. Keyset paging (Chapter 8): the next page starts below the
     * last entry seen, compared on (created_at, id), which the index ix_ledger_account_created serves.
     * OFFSET would make the database read and throw away every row before the page.
     */
    public StatementPage statement(Connection connection, AccountId account, int limit, Optional<UUID> before)
            throws SQLException {
        if (limit < 1 || limit > 500) {
            throw new IllegalArgumentException("limit must be between 1 and 500");
        }
        String keyset = before.isPresent()
                ? " and (e.created_at, e.id) < (select b.created_at, b.id from ledger_entry b where b.id = ? and b.account_id = ?)"
                : "";
        try (PreparedStatement statement = connection.prepareStatement(
                "select e.id, e.transfer_id, e.direction, e.amount, e.currency, e.created_at from ledger_entry e"
                        + " where e.account_id = ?" + keyset
                        + " order by e.created_at desc, e.id desc limit ?")) {
            int parameter = 1;
            statement.setObject(parameter++, account.value());
            if (before.isPresent()) {
                statement.setObject(parameter++, before.get());
                statement.setObject(parameter++, account.value());
            }
            // One row more than asked for tells us whether another page exists.
            statement.setInt(parameter, limit + 1);
            List<StatementLine> lines = new ArrayList<>();
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    lines.add(new StatementLine(
                            row.getObject("id", UUID.class),
                            row.getObject("transfer_id", UUID.class),
                            EntryDirection.valueOf(row.getString("direction")),
                            new Money(row.getBigDecimal("amount"), Currency.getInstance(row.getString("currency"))),
                            row.getObject("created_at", OffsetDateTime.class).toInstant()));
                }
            }
            if (lines.size() <= limit) {
                return new StatementPage(List.copyOf(lines), Optional.empty());
            }
            List<StatementLine> page = List.copyOf(lines.subList(0, limit));
            return new StatementPage(page, Optional.of(page.getLast().entryId()));
        }
    }

    /**
     * Chapter 8's reconciliation, as one query: every balance equals opening balance + credits - debits, every
     * completed transfer has exactly one matching debit and one matching credit, and no entry is in a currency
     * its account does not hold. An empty list means the ledger reconciles.
     */
    public List<ReconciliationProblem> reconcile(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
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
                select 'unbalanced-transfer', t.id,
                       format('%s matching debit(s), %s matching credit(s), %s entries in all',
                              count(e.id) filter (where e.direction = 'DEBIT' and e.account_id = t.source_account_id
                                                  and e.amount = t.amount and e.currency = t.currency),
                              count(e.id) filter (where e.direction = 'CREDIT' and e.account_id = t.destination_account_id
                                                  and e.amount = t.amount and e.currency = t.currency),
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
                select 'currency-mismatch', e.id, format('entry in %s on a %s account', e.currency, a.currency)
                from ledger_entry e
                join account a on a.id = e.account_id
                where e.currency <> a.currency""");
             ResultSet row = statement.executeQuery()) {
            List<ReconciliationProblem> problems = new ArrayList<>();
            while (row.next()) {
                problems.add(new ReconciliationProblem(row.getString("problem"), row.getObject("subject", UUID.class),
                        row.getString("detail")));
            }
            return List.copyOf(problems);
        }
    }
}
