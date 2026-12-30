package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountRestoreTest {

    private static final AccountId ID = AccountId.parse("aaaaaaaa-0000-4000-8000-000000000001");

    @Test
    void restoresAnAccountWithItsHistoryAndItsRules() {
        Account frozen = Account.restore(ID, "FF00ASHA0001", Money.of("5000.00", "USD"), Money.of("4975.00", "USD"),
                AccountStatus.FROZEN);

        assertThat(frozen.balance()).isEqualTo(Money.of("4975.00", "USD"));
        assertThat(frozen.openingBalance()).isEqualTo(Money.of("5000.00", "USD"));
        assertThatThrownBy(() -> frozen.debit(Money.of("1.00", "USD"))).isInstanceOf(AccountNotActiveException.class);
    }

    @Test
    void refusesValuesNoAccountCouldHave() {
        assertThatThrownBy(() -> Account.restore(ID, "FF00ASHA0001", Money.of("5.00", "USD"), Money.of("5.00", "EUR"),
                AccountStatus.ACTIVE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Account.restore(ID, "FF00ASHA0001", Money.of("5.00", "USD"), Money.of("-1.00", "USD"),
                AccountStatus.ACTIVE)).isInstanceOf(IllegalArgumentException.class);
    }
}
