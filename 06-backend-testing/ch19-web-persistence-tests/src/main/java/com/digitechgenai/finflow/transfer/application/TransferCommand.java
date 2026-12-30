package com.digitechgenai.finflow.transfer.application;

import java.util.Objects;
import java.util.UUID;

import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;

/**
 * A validated request to move money, independent of HTTP. Invariants that need no database
 * access are enforced here so every caller (REST, messaging, batch) gets them for free.
 */
public record TransferCommand(
        UUID initiatedBy,
        IdempotencyKey idempotencyKey,
        UUID sourceAccountId,
        UUID destinationAccountId,
        Money amount,
        String reference) {

    public TransferCommand {
        Objects.requireNonNull(initiatedBy, "initiatedBy");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(sourceAccountId, "sourceAccountId");
        Objects.requireNonNull(destinationAccountId, "destinationAccountId");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new InvalidMoneyException("Transfer amount must be greater than zero");
        }
        if (sourceAccountId.equals(destinationAccountId)) {
            throw new SameAccountTransferException();
        }
        reference = (reference == null || reference.isBlank()) ? null : reference.strip();
    }

    public String fingerprint() {
        return TransferFingerprint.of(this);
    }
}
