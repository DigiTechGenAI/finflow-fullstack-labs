package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

/**
 * The destination account does not exist. Reported as a business rule (422), not a 404,
 * because the URL the client called (/transfers) does exist.
 */
public class DestinationAccountInvalidException extends BusinessRuleViolationException {

    public DestinationAccountInvalidException(UUID accountId) {
        super("destination-account-invalid", "Destination account " + accountId + " cannot receive transfers.");
    }
}
