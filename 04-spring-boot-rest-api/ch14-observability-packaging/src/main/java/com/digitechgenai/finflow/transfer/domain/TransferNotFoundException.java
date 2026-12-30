package com.digitechgenai.finflow.transfer.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;

public class TransferNotFoundException extends ResourceNotFoundException {

    public TransferNotFoundException(UUID transferId) {
        super("transfer-not-found", "Transfer " + transferId + " was not found.");
    }
}
