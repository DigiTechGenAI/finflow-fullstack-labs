package com.digitechgenai.finflow.shared.collect;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;

import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenericsTest {

    private static Account account(String id, String number) {
        return new Account(AccountId.parse(id), number, Money.of("1.00", "USD"));
    }

    @Test
    void pageKeepsItsTypeParameterAndCopiesItsItems() throws Exception {
        var componentType = Page.class.getRecordComponents()[0].getGenericType();
        assertThat(componentType).isInstanceOf(ParameterizedType.class);
        assertThat(componentType.getTypeName()).isEqualTo("java.util.List<T>");

        List<String> source = new ArrayList<>(List.of("a", "b"));
        Page<String> page = new Page<>(source, null);
        source.add("c");
        assertThat(page.items()).containsExactly("a", "b");
        assertThatThrownBy(() -> page.items().add("d")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void indexByIdWorksForAnyIdentifiedTypeAndKeepsOrder() {
        Account first = account("a0000000-0000-0000-0000-000000000002", "FF00ASHA0002");
        Account second = account("a0000000-0000-0000-0000-000000000001", "FF00ASHA0001");

        Map<AccountId, Account> index = Identified.indexById(List.of(first, second));

        assertThat(index.keySet()).containsExactly(first.id(), second.id());
        assertThat(index.get(second.id())).isSameAs(second);
    }

    @Test
    void indexByIdRejectsDuplicatesInsteadOfOverwriting() {
        Account one = account("a0000000-0000-0000-0000-000000000001", "FF00ASHA0001");
        Account copy = account("a0000000-0000-0000-0000-000000000001", "FF00OTHER001");
        assertThatIllegalArgumentException().isThrownBy(() -> Identified.indexById(List.of(one, copy)))
                .withMessage("Duplicate identifier: a0000000-0000-0000-0000-000000000001");
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void aRawTypeLetsTheWrongElementInAndTheFailureAppearsFarAway() {
        List<Money> amounts = new ArrayList<>();
        List raw = amounts;                 // compiles, with "rawtypes" and "unchecked" warnings
        raw.add("12.50");                   // heap pollution: a String inside a List<Money>

        assertThat(amounts).hasSize(1);     // nothing has failed yet
        assertThatThrownBy(() -> {
            Money first = amounts.getFirst();      // the cast the compiler inserted fails here
            first.isPositive();
        }).isInstanceOf(ClassCastException.class);
    }
}
