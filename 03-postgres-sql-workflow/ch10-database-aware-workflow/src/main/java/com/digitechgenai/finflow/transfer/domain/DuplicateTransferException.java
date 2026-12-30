package com.digitechgenai.finflow.transfer.domain;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

import java.util.UUID;

/**
 * A transfer with this ID already exists. The database's primary key decided it, not a check in Java: two
 * concurrent attempts with the same ID cannot both pass, and the loser's whole transaction is rolled back.
 */
public class DuplicateTransferException extends BusinessRuleViolationException {

    public DuplicateTransferException(UUID transferId) {
        super("duplicate-transfer", "A transfer with ID " + transferId + " already exists; nothing was changed.");
    }
}
