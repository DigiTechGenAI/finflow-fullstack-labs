package com.digitechgenai.finflow.ledger.domain;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One side of a transfer. Immutable: the ledger only ever appends entries. {@code sequence} orders the
 * entries of one ledger; it starts at 1.
 */
public record LedgerEntry(long sequence, UUID transferId, AccountId accountId, EntryDirection direction,
                          Money amount, Instant createdAt) {

    public LedgerEntry {
        if (sequence < 1) {
            throw new IllegalArgumentException("sequence must be positive");
        }
        Objects.requireNonNull(transferId, "transferId");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(createdAt, "createdAt");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("An entry's amount must be positive; the direction gives the sign");
        }
    }
}
