package com.digitechgenai.finflow.shared.money;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyEqualityTest {

    @Test
    void bigDecimalEqualsComparesScaleAsWellAsValue() {
        BigDecimal two = new BigDecimal("2.0");
        BigDecimal twoPointZeroZero = new BigDecimal("2.00");

        assertThat(two.equals(twoPointZeroZero)).isFalse();
        assertThat(two.compareTo(twoPointZeroZero)).isZero();
        assertThat(new HashSet<>(List.of(two, twoPointZeroZero))).hasSize(2);
    }

    @Test
    void moneyIsEqualWhenItsValueIsEqualBecauseTheScaleIsNormalised() {
        Money a = new Money(new BigDecimal("2.0"), Currency.getInstance("USD"));
        Money b = Money.of("2.00", "USD");

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
        assertThat(new HashSet<>(List.of(a, b))).hasSize(1);
    }

    @Test
    void theSameNumberInAnotherCurrencyIsDifferentMoney() {
        assertThat(Money.of("2.00", "USD")).isNotEqualTo(Money.of("2.00", "EUR"));
    }
}
