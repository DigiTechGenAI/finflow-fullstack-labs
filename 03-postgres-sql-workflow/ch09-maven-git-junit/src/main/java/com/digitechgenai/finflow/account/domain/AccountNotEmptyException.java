package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

import java.util.UUID;

/** Chapter 6 only: no API endpoint closes accounts, so Chapters 12 to 20 have no such rule. */
public class AccountNotEmptyException extends BusinessRuleViolationException {

    public AccountNotEmptyException(UUID accountId) {
        super("account-not-empty", "Account " + accountId + " still holds money and cannot be closed.");
    }
}
