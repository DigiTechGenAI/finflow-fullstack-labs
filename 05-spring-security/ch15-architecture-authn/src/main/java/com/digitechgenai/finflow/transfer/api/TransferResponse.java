package com.digitechgenai.finflow.transfer.api;

import java.time.Instant;
import java.util.UUID;

import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferStatus;

/** Response body. A DTO, so the JPA entity never leaks into the API contract. */
public record TransferResponse(
        UUID id,
        TransferStatus status,
        UUID sourceAccountId,
        UUID destinationAccountId,
        String amount,
        String currency,
        String reference,
        Instant createdAt) {

    static TransferResponse from(Transfer transfer) {
        return new TransferResponse(
                transfer.id(),
                transfer.status(),
                transfer.sourceAccountId(),
                transfer.destinationAccountId(),
                transfer.amount().toPlainString(),
                transfer.amount().currency().getCurrencyCode(),
                transfer.reference(),
                transfer.createdAt());
    }
}
