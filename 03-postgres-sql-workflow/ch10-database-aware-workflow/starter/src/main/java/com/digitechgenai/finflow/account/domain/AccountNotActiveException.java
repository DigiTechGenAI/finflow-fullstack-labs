package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

public class AccountNotActiveException extends BusinessRuleViolationException {

    public AccountNotActiveException(UUID accountId, AccountStatus status) {
        super("account-not-active", "Account " + accountId + " is " + status + " and cannot be used for transfers.");
    }
}
