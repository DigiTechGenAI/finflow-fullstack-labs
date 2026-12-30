package com.digitechgenai.finflow.shared.money;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    private static final Currency USD = Currency.getInstance("USD");

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
            "25,      USD, 25.00",
            "25.5,    USD, 25.50",
            "25.500,  USD, 25.50",
            "0.000,   USD, 0.00",
            "1250,    EUR, 1250.00",
            "5000,    JPY, 5000",
            "5000.00, JPY, 5000",
            "1.2,     BHD, 1.200",
            "1.234,   BHD, 1.234",
    })
    void normalisesToTheCurrencyMinorUnitScale(String amount, String currency, String expected) {
        assertThat(Money.of(amount, currency).toPlainString()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"0.001, USD", "25.555, EUR", "1.5, JPY", "1.2345, BHD"})
    void rejectsMoreDecimalPlacesThanTheCurrencyAllowsInsteadOfRounding(String amount, String currency) {
        assertThatThrownBy(() -> Money.of(amount, currency))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessageContaining("decimal places");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"XYZ", "usd", "US", "EURO"})
    void rejectsUnknownCurrencyCodes(String code) {
        assertThatThrownBy(() -> Money.of("1.00", code))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessage("Unknown currency code: " + code);
    }

    @Test
    void rejectsCurrenciesWithoutAFixedMinorUnit() {
        // Gold (XAU) is an ISO 4217 code, but getDefaultFractionDigits() returns -1 for it.
        assertThatThrownBy(() -> Money.of("1", "XAU"))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessageContaining("no fixed minor unit");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"abc", " 25.00", "25.00 ", "1,250.00", "$5", "NaN", "Infinity"})
    void rejectsTextThatIsNotADecimalNumber(String amount) {
        assertThatThrownBy(() -> Money.of(amount, "USD"))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessage("Amount is not a valid decimal number");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"1E+3, 1000.00", "1e3, 1000.00", "2.5E-1, 0.25"})
    void acceptsExponentNotationBecauseBigDecimalDoes(String amount, String expected) {
        // Pinned on purpose: Money accepts any BigDecimal text. The API's request pattern (Chapter 13)
        // and the browser form (Chapter 3) are where "1e3" is refused as user input.
        assertThat(Money.of(amount, "USD").toPlainString()).isEqualTo(expected);
    }

    @Test
    void allowsNegativeAndZeroAmountsButNeitherIsPositive() {
        assertThat(Money.of("-5.00", "USD").isPositive()).isFalse();
        assertThat(Money.zero(USD).isPositive()).isFalse();
        assertThat(Money.of("0.01", "USD").isPositive()).isTrue();
    }

    @Test
    void addsExactlyWhereDoubleDrifts() {
        assertThat(0.1 + 0.2).isNotEqualTo(0.3);
        assertThat(Money.of("0.10", "USD").plus(Money.of("0.20", "USD"))).isEqualTo(Money.of("0.30", "USD"));
    }

    @Test
    void tenDimesMakeExactlyOneDollar() {
        Money total = Money.zero(USD);
        for (int i = 0; i < 10; i++) {
            total = total.plus(Money.of("0.10", "USD"));
        }
        assertThat(total.toPlainString()).isEqualTo("1.00");
    }

    @Test
    void subtractsBelowZero() {
        assertThat(Money.of("5.00", "USD").minus(Money.of("7.50", "USD")).toPlainString()).isEqualTo("-2.50");
    }

    @Test
    void comparesByValueWhateverTheInputScale() {
        assertThat(Money.of("9.9", "USD").isLessThan(Money.of("10", "USD"))).isTrue();
        assertThat(Money.of("10.00", "USD").isLessThan(Money.of("10", "USD"))).isFalse();
    }

    @Test
    void refusesToMixCurrencies() {
        Money dollars = Money.of("1.00", "USD");
        Money euros = Money.of("1.00", "EUR");
        assertThatThrownBy(() -> dollars.plus(euros)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Currency mismatch: USD vs EUR");
        assertThatThrownBy(() -> dollars.minus(euros)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dollars.isLessThan(euros)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neverPrintsScientificNotation() {
        assertThat(new BigDecimal("1E+6").toString()).isEqualTo("1E+6");
        assertThat(new Money(new BigDecimal("1E+6"), USD).toPlainString()).isEqualTo("1000000.00");
        assertThat(Money.zero(Currency.getInstance("JPY")).toPlainString()).isEqualTo("0");
    }

    @Test
    void requiresAnAmountAndACurrency() {
        assertThatNullPointerException().isThrownBy(() -> new Money(null, USD)).withMessage("amount");
        assertThatNullPointerException().isThrownBy(() -> new Money(BigDecimal.ONE, null)).withMessage("currency");
    }
}
