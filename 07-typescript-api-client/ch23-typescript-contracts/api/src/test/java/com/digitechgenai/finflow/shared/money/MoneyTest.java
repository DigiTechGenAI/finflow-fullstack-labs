package com.digitechgenai.finflow.shared.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    @ParameterizedTest
    @ValueSource(strings = {"100", "100.0", "100.00", "100.0000"})
    void normalisesToTheCurrencyMinorUnitScale(String input) {
        Money money = Money.of(input, "USD");

        assertThat(money.toPlainString()).isEqualTo("100.00");
        assertThat(money).isEqualTo(Money.of("100.00", "USD"));
    }

    @Test
    void rejectsMoreDecimalPlacesThanTheCurrencyAllowsInsteadOfRounding() {
        assertThatThrownBy(() -> Money.of("10.005", "EUR"))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessageContaining("more than 2 decimal places");
    }

    @Test
    void usesZeroDecimalPlacesForJapaneseYen() {
        assertThat(Money.of("1500", "JPY").toPlainString()).isEqualTo("1500");
        assertThatThrownBy(() -> Money.of("1500.5", "JPY")).isInstanceOf(InvalidMoneyException.class);
    }

    @Test
    void rejectsUnknownCurrencyCodes() {
        assertThatThrownBy(() -> Money.of("10.00", "XYZ"))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessageContaining("Unknown currency");
    }

    @Test
    void rejectsCodesThatAreNotMoneyAtAll() {
        // Chapter 20, found by the coverage report: XAU (gold) and XXX ("no currency") are valid
        // ISO 4217 codes without a minor unit. Java reports -1 decimal places for them.
        assertThatThrownBy(() -> Money.of("10", "XAU"))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessageContaining("no fixed minor unit");
    }

    @Test
    void rejectsNonNumericAmounts() {
        assertThatThrownBy(() -> Money.of("ten", "USD")).isInstanceOf(InvalidMoneyException.class);
    }

    @Test
    void addsAndSubtractsExactlyWhereDoubleWouldDrift() {
        // 0.1 + 0.2 != 0.3 in binary floating point; BigDecimal keeps it exact.
        Money sum = Money.of("0.10", "EUR").plus(Money.of("0.20", "EUR"));

        assertThat(sum).isEqualTo(Money.of("0.30", "EUR"));
        assertThat(Money.of("1.00", "EUR").minus(Money.of("0.01", "EUR")).toPlainString()).isEqualTo("0.99");
    }

    @Test
    void refusesToMixCurrencies() {
        assertThatThrownBy(() -> Money.of("1.00", "EUR").plus(Money.of("1.00", "USD")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Currency mismatch");
    }
}
