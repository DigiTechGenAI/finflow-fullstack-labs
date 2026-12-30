package com.digitechgenai.finflow.transfer.domain;

import java.math.BigDecimal;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;
import com.digitechgenai.finflow.shared.money.Money;

public class TransferLimitExceededException extends BusinessRuleViolationException {

    public TransferLimitExceededException(Money amount, BigDecimal limit) {
        super("transfer-limit-exceeded", "The amount " + amount.currency().getCurrencyCode() + " "
                + amount.toPlainString() + " exceeds the single-transfer limit of "
                + amount.currency().getCurrencyCode() + " " + limit.toPlainString() + ".");
    }
}
