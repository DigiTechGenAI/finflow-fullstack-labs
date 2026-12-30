package com.digitechgenai.finflow.transfer.domain;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

public class SameAccountTransferException extends BusinessRuleViolationException {

    public SameAccountTransferException() {
        super("same-account-transfer", "Source and destination accounts must be different.");
    }
}
