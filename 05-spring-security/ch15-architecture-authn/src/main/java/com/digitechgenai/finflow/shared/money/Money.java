package com.digitechgenai.finflow.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * An amount of money in one currency.
 *
 * <p>The amount is always held at the currency's minor-unit scale (2 for USD and EUR).
 * Values with more decimal places than the currency allows are rejected, never rounded:
 * silently rounding a customer's input is a defect, not a convenience.
 */
public record Money(BigDecimal amount, Currency currency) {

    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        int minorUnits = currency.getDefaultFractionDigits();
        if (minorUnits < 0) {
            throw new InvalidMoneyException("Currency " + currency + " has no fixed minor unit");
        }
        if (amount.stripTrailingZeros().scale() > minorUnits) {
            throw new InvalidMoneyException(
                    "Amount " + amount.toPlainString() + " has more than " + minorUnits
                            + " decimal places for " + currency);
        }
        amount = amount.setScale(minorUnits, RoundingMode.UNNECESSARY);
    }

    public static Money of(String amount, String currencyCode) {
        try {
            return new Money(new BigDecimal(amount), Currency.getInstance(currencyCode));
        } catch (NumberFormatException | NullPointerException ex) {
            throw new InvalidMoneyException("Amount is not a valid decimal number");
        } catch (IllegalArgumentException ex) {
            // Currency.getInstance rejects unknown ISO 4217 codes with IllegalArgumentException
            if (ex instanceof InvalidMoneyException invalid) {
                throw invalid;
            }
            throw new InvalidMoneyException("Unknown currency code: " + currencyCode);
        }
    }

    public static Money zero(Currency currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.subtract(other.amount), currency);
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    public boolean isLessThan(Money other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount) < 0;
    }

    /** Plain decimal text, e.g. "1250.00" — never scientific notation. */
    public String toPlainString() {
        return amount.toPlainString();
    }

    private void requireSameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            // Mixing currencies is a programming error here; business-level checks happen earlier.
            throw new IllegalArgumentException("Currency mismatch: " + currency + " vs " + other.currency);
        }
    }
}
