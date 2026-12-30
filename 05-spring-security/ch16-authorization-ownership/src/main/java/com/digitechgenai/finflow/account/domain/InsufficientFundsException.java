package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

public class InsufficientFundsException extends BusinessRuleViolationException {

    public InsufficientFundsException(UUID accountId) {
        super("insufficient-funds", "Account " + accountId + " has insufficient funds for this transfer.");
    }
}
