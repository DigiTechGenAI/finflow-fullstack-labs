package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;

/**
 * Raised both when the account does not exist and when it belongs to someone else.
 * Returning the same 404 for both prevents callers from discovering valid account IDs.
 */
public class AccountNotFoundException extends ResourceNotFoundException {

    public AccountNotFoundException(UUID accountId) {
        super("account-not-found", "Account " + accountId + " was not found.");
    }
}
