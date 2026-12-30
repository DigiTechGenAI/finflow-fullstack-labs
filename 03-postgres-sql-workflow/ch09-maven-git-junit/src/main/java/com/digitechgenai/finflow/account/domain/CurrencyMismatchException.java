package com.digitechgenai.finflow.account.domain;

import java.util.Currency;
import java.util.UUID;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

public class CurrencyMismatchException extends BusinessRuleViolationException {

    public CurrencyMismatchException(UUID accountId, Currency accountCurrency, Currency requested) {
        super("currency-mismatch",
                "Account " + accountId + " holds " + accountCurrency + " but the transfer is in " + requested + ".");
    }
}
