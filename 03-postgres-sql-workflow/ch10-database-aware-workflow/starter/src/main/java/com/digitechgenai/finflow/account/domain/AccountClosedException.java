package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

public class AccountClosedException extends BusinessRuleViolationException {

    public AccountClosedException(UUID accountId) {
        super("account-closed", "Account " + accountId + " is closed and cannot be frozen.");
    }
}
