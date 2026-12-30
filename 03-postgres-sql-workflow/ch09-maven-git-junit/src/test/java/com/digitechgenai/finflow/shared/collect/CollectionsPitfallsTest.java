package com.digitechgenai.finflow.shared.collect;

import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Learning tests: what the JDK collections do, so that the ledger's choices make sense. */
class CollectionsPitfallsTest {

    @Test
    void changingAListWhileIteratingItUsuallyFailsFast() {
        List<String> references = new ArrayList<>(List.of("", "rent", "gift"));
        assertThatThrownBy(() -> {
            for (String reference : references) {
                if (reference.isEmpty()) {
                    references.remove(reference);
                }
            }
        }).isInstanceOf(ConcurrentModificationException.class);
    }

    @Test
    void butRemovingTheSecondToLastElementFailsSilently() {
        // Fail-fast is "best effort": here the loop simply ends early and "" at the end is never seen.
        List<String> references = new ArrayList<>(List.of("rent", "", ""));
        List<String> examined = new ArrayList<>();
        for (String reference : references) {
            examined.add(reference);
            if (reference.isEmpty()) {
                references.remove(reference);
            }
        }
        assertThat(examined).containsExactly("rent", "");
        assertThat(references).containsExactly("rent", "");
    }

    @Test
    void anIteratorCanRemoveSafely() {
        List<String> references = new ArrayList<>(List.of("rent", "", "gift", ""));
        var iterator = references.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().isEmpty()) {
                iterator.remove();
            }
        }
        assertThat(references).containsExactly("rent", "gift");
    }

    @Test
    void unmodifiableListIsALiveViewButListCopyOfIsASnapshot() {
        List<String> entries = new ArrayList<>(List.of("first"));
        List<String> view = Collections.unmodifiableList(entries);
        List<String> snapshot = List.copyOf(entries);

        entries.add("second");

        assertThat(view).containsExactly("first", "second");
        assertThat(snapshot).containsExactly("first");
        assertThatThrownBy(() -> view.add("third")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void bigDecimalKeysWithDifferentScalesAreDifferentKeys() {
        Map<BigDecimal, String> byAmount = new HashMap<>();
        byAmount.put(new BigDecimal("2.0"), "first");
        byAmount.put(new BigDecimal("2.00"), "second");
        assertThat(byAmount).hasSize(2);

        Map<Money, String> byMoney = new HashMap<>();
        byMoney.put(Money.of("2.0", "USD"), "first");
        byMoney.put(Money.of("2.00", "USD"), "second");
        assertThat(byMoney).hasSize(1).containsValue("second");
    }

    @Test
    void listOfRejectsNullsWhileArrayListAcceptsThem() {
        List<String> list = new ArrayList<>();
        list.add(null);
        assertThat(list).hasSize(1);
        assertThatThrownBy(() -> List.copyOf(list)).isInstanceOf(NullPointerException.class);
    }
}
