package com.digitechgenai.finflow.transfer.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.account.application.AccountService;
import com.digitechgenai.finflow.account.application.AccountService.TransferParties;
import com.digitechgenai.finflow.ledger.application.LedgerService;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * The core of a transfer: one database transaction that locks both accounts, moves the money,
 * stores the transfer and writes its two ledger entries. Either all of it commits or none of it.
 * Chapter 13 puts an HTTP API, idempotency keys and limits in front of this core.
 */
@Service
public class TransferService {

    private final AccountService accounts;
    private final LedgerService ledger;
    private final TransferRepository transfers;
    private final Clock clock;

    public TransferService(AccountService accounts, LedgerService ledger, TransferRepository transfers, Clock clock) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.transfers = transfers;
        this.clock = clock;
    }

    @Transactional
    public Transfer transfer(UUID sourceId, UUID destinationId, Money amount, String reference) {
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("A transfer amount must be positive");
        }
        if (sourceId.equals(destinationId)) {
            throw new SameAccountTransferException();
        }
        // PostgreSQL stores microseconds. Truncating here means the value in memory is the value
        // that will be read back, which matters when createdAt becomes a pagination cursor.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

        TransferParties parties = accounts.lockForTransfer(sourceId, destinationId); // rows locked until commit
        parties.source().debit(amount);        // active, same currency, sufficient funds
        parties.destination().credit(amount);  // active, same currency

        Transfer transfer = transfers.save(Transfer.completed(sourceId, destinationId, amount, reference, now));
        ledger.recordTransfer(transfer.id(), sourceId, destinationId, amount, now);
        return transfer; // the account changes are flushed by dirty checking at commit
    }
}
