package com.digitechgenai.finflow.transfer.application;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.persistence.JdbcAccountRepository;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.ledger.persistence.JdbcLedgerRepository;
import com.digitechgenai.finflow.persistence.DataAccessException;
import com.digitechgenai.finflow.persistence.SqlStates;
import com.digitechgenai.finflow.persistence.Transactions;
import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;
import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.DuplicateTransferException;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Moves money between two accounts in PostgreSQL. One transfer is one transaction: lock both accounts, let the
 * domain objects check the rules, write the transfer, two entries and two balances, commit. If anything fails,
 * the rollback undoes every write, so the database never shows half a transfer.
 */
public final class JdbcTransferService {

    private final DataSource dataSource;
    private final Clock clock;
    private final JdbcAccountRepository accounts = new JdbcAccountRepository();
    private final JdbcLedgerRepository ledger = new JdbcLedgerRepository();
    /** Runs after the debit is written and before the credit. A no-op, except in the rollback test. */
    private final Consumer<UUID> afterDebit;

    public JdbcTransferService(DataSource dataSource, Clock clock) {
        this(dataSource, clock, transferId -> { });
    }

    JdbcTransferService(DataSource dataSource, Clock clock, Consumer<UUID> afterDebit) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.afterDebit = Objects.requireNonNull(afterDebit, "afterDebit");
    }

    /**
     * Attempts a transfer with an ID chosen by the caller. The same ID twice is refused with code
     * duplicate-transfer and changes nothing, so a caller that is unsure whether its first attempt arrived can
     * safely try again with the same ID.
     *
     * @throws DataAccessException for database failures that are not business outcomes
     */
    public TransferOutcome transfer(UUID transferId, TransferRequest request) {
        Objects.requireNonNull(transferId, "transferId");
        Objects.requireNonNull(request, "request");
        try {
            Instant at = Transactions.inTransaction(dataSource, connection -> move(connection, transferId, request));
            return new TransferOutcome.Completed(request, transferId, at);
        } catch (BusinessRuleViolationException refused) {
            return new TransferOutcome.Refused(request, refused.code());
        } catch (ResourceNotFoundException notFound) {
            return new TransferOutcome.NotFound(request, notFound.code());
        } catch (InvalidMoneyException invalid) {
            return new TransferOutcome.Invalid(request, invalid.getMessage());
        } catch (SQLException failure) {
            throw new DataAccessException("Transfer " + transferId + " failed", failure);
        }
    }

    private Instant move(Connection connection, UUID transferId, TransferRequest request) throws SQLException {
        Money amount = request.amount();
        if (!amount.isPositive()) {
            throw new InvalidMoneyException("Transfer amount must be greater than zero");
        }
        if (request.source().equals(request.destination())) {
            throw new SameAccountTransferException();
        }

        // Lock both rows in one fixed order, whatever the direction of the transfer. If A->B locked A first and
        // B->A locked B first, each could wait for the other forever (PostgreSQL would cancel one: a deadlock).
        // Any order works, as long as every transaction uses the same one.
        // The rows are read as they are locked, so the balances cannot change before this transaction ends.
        Map<AccountId, Account> locked = new HashMap<>();
        for (AccountId id : List.of(request.source(), request.destination()).stream()
                .sorted(Comparator.comparing(AccountId::value)).toList()) {
            locked.put(id, accounts.lockById(connection, id).orElseThrow(() -> new AccountNotFoundException(id.value())));
        }
        Account source = locked.get(request.source());
        Account destination = locked.get(request.destination());

        // The domain rules from Chapters 5 and 6: active, same currency, enough money. They throw to refuse.
        source.debit(amount);
        destination.credit(amount);

        Instant at = clock.instant().truncatedTo(ChronoUnit.MICROS); // PostgreSQL stores microseconds
        insertTransfer(connection, transferId, request, at);
        ledger.insertEntry(connection, transferId, source.id(), EntryDirection.DEBIT, amount, at);
        accounts.updateBalance(connection, source);
        afterDebit.accept(transferId);
        ledger.insertEntry(connection, transferId, destination.id(), EntryDirection.CREDIT, amount, at);
        accounts.updateBalance(connection, destination);
        return at;
    }

    private void insertTransfer(Connection connection, UUID transferId, TransferRequest request, Instant at)
            throws SQLException {
        try {
            ledger.insertCompletedTransfer(connection, transferId, request.source(), request.destination(),
                    request.amount(), at);
        } catch (SQLException failure) {
            // The transfer table's only unique constraint is its primary key, so 23505 here means this ID exists.
            if (SqlStates.UNIQUE_VIOLATION.equals(failure.getSQLState())) {
                throw new DuplicateTransferException(transferId);
            }
            throw failure;
        }
    }
}
