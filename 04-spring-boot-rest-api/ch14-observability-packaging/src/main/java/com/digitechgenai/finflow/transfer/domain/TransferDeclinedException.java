package com.digitechgenai.finflow.transfer.domain;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

/**
 * The risk check declined the transfer. The customer sees a generic message; the reason code
 * is for operators only, because telling a fraudster which rule fired helps the fraudster.
 */
public class TransferDeclinedException extends BusinessRuleViolationException {

    private final String reasonCode;

    public TransferDeclinedException(String reasonCode) {
        super("transfer-declined", "The transfer was declined.");
        this.reasonCode = reasonCode;
    }

    public String reasonCode() {
        return reasonCode;
    }
}
