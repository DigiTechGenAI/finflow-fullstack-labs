package com.digitechgenai.finflow.shared.money;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How BigDecimal behaves, and where FinFlow allows rounding: only at a point the business has named. */
class RoundingTest {

    @Test
    void aDoubleLiteralIsNotTheDecimalItLooksLike() {
        assertThat(new BigDecimal(0.1).toPlainString())
                .isEqualTo("0.1000000000000000055511151231257827021181583404541015625");
        assertThat(BigDecimal.valueOf(0.1).toPlainString()).isEqualTo("0.1");
        assertThat(new BigDecimal("0.1").toPlainString()).isEqualTo("0.1");
    }

    @ParameterizedTest(name = "{0}: HALF_EVEN {1}, HALF_UP {2}")
    @CsvSource({"1.005, 1.00, 1.01", "1.015, 1.02, 1.02", "1.025, 1.02, 1.03", "-1.005, -1.00, -1.01"})
    void halfEvenRoundsTiesToTheEvenNeighbour(String value, String halfEven, String halfUp) {
        assertThat(new BigDecimal(value).setScale(2, RoundingMode.HALF_EVEN)).isEqualByComparingTo(halfEven);
        assertThat(new BigDecimal(value).setScale(2, RoundingMode.HALF_UP)).isEqualByComparingTo(halfUp);
    }

    @Test
    void unnecessaryRefusesToRound() {
        assertThatThrownBy(() -> new BigDecimal("1.005").setScale(2, RoundingMode.UNNECESSARY))
                .isInstanceOf(ArithmeticException.class)
                .hasMessage("Rounding necessary");
    }

    @Test
    void divisionWithoutARoundingRuleFailsWhenTheResultDoesNotEnd() {
        assertThatThrownBy(() -> new BigDecimal("12.50").divide(BigDecimal.valueOf(12)))
                .isInstanceOf(ArithmeticException.class)
                .hasMessageContaining("Non-terminating decimal expansion");
    }

    @Test
    void moneyNeverRoundsSoTheCallerMustDecideWhereRoundingHappens() {
        Currency usd = Currency.getInstance("USD");
        BigDecimal monthly = new BigDecimal("12.50").divide(BigDecimal.valueOf(12), 4, RoundingMode.HALF_EVEN);
        assertThat(monthly.toPlainString()).isEqualTo("1.0417");

        assertThatThrownBy(() -> new Money(monthly, usd)).isInstanceOf(InvalidMoneyException.class);
        assertThat(new Money(monthly.setScale(2, RoundingMode.HALF_EVEN), usd).toPlainString()).isEqualTo("1.04");
    }
}
