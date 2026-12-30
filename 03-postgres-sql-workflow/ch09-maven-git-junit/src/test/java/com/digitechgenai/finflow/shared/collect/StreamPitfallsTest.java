package com.digitechgenai.finflow.shared.collect;

import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Learning tests: how streams behave, so that the statement and analytics code make sense. */
class StreamPitfallsTest {

    @Test
    void toMapWithoutAMergeFunctionFailsOnADuplicateKey() {
        List<String> references = List.of("rent", "gift", "rent");
        assertThatIllegalStateException()
                .isThrownBy(() -> references.stream().collect(Collectors.toMap(Function.identity(), String::length)))
                .withMessageStartingWith("Duplicate key rent");

        Map<String, Integer> counts = references.stream()
                .collect(Collectors.toMap(Function.identity(), reference -> 1, Integer::sum));
        assertThat(counts).containsEntry("rent", 2).containsEntry("gift", 1);
    }

    @Test
    void aStreamCanBeConsumedOnlyOnce() {
        Stream<String> stream = Stream.of("a", "b");
        assertThat(stream.count()).isEqualTo(2);
        assertThatIllegalStateException().isThrownBy(stream::toList)
                .withMessage("stream has already been operated upon or closed");
    }

    @Test
    void intermediateOperationsDoNothingUntilATerminalOperation() {
        List<String> seen = new ArrayList<>();
        Stream<String> pending = Stream.of("a", "b", "c").peek(seen::add).filter(letter -> !letter.equals("b"));
        assertThat(seen).isEmpty();

        assertThat(pending.findFirst()).contains("a");
        assertThat(seen).containsExactly("a");      // short-circuited: "b" and "c" were never looked at
    }

    @Test
    void doubleStreamSumHidesSomeErrorsButNotAll() {
        // DoubleStream.sum() may use compensated summation (its Javadoc says so): ten dimes happen to give 1.0,
        // while reduce(Double::sum) and a plain loop give 0.9999999999999999. It is still binary floating point.
        List<Money> dimes = Collections.nCopies(10, Money.of("0.10", "USD"));

        assertThat(dimes.stream().mapToDouble(money -> money.amount().doubleValue()).sum()).isEqualTo(1.0);
        assertThat(dimes.stream().mapToDouble(money -> money.amount().doubleValue()).reduce(0, Double::sum))
                .isEqualTo(0.9999999999999999);
        assertThat(DoubleStream.of(0.1, 0.2).sum()).isEqualTo(0.30000000000000004);

        assertThat(dimes.stream().reduce(Money.of("0", "USD"), Money::plus).toPlainString()).isEqualTo("1.00");
    }

    @Test
    void streamToListIsUnmodifiable() {
        List<String> list = Stream.of("a").toList();
        assertThatThrownBy(() -> list.add("b")).isInstanceOf(UnsupportedOperationException.class);
    }
}
