package com.digitechgenai.finflow.transfer.domain;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

public class CurrencyNotSupportedException extends BusinessRuleViolationException {

    public CurrencyNotSupportedException(String currencyCode) {
        super("currency-not-supported", "Transfers in " + currencyCode + " are not supported.");
    }
}
