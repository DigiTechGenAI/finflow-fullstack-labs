package com.digitechgenai.finflow.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

// STARTER: this compiles and looks reasonable. The tests show what is wrong with it.
public record Money(BigDecimal amount, Currency currency) {

    public static Money of(String amount, String currencyCode) {
        double value = Double.parseDouble(amount);
        return new Money(new BigDecimal(value).setScale(2, RoundingMode.HALF_UP), Currency.getInstance(currencyCode));
    }

    public static Money zero(Currency currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public Money plus(Money other) {
        return new Money(BigDecimal.valueOf(amount.doubleValue() + other.amount.doubleValue()), currency);
    }

    public Money minus(Money other) {
        return new Money(BigDecimal.valueOf(amount.doubleValue() - other.amount.doubleValue()), currency);
    }

    public boolean isPositive() {
        return amount.doubleValue() > 0;
    }

    public boolean isLessThan(Money other) {
        return amount.doubleValue() < other.amount.doubleValue();
    }

    public String toPlainString() {
        return amount.toString();
    }
}
