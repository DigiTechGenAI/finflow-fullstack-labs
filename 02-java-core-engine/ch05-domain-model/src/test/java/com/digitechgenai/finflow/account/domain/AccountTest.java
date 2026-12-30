package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class AccountTest {

    private static Money usd(String amount) {
        return Money.of(amount, "USD");
    }

    private static Account account(String openingBalance) {
        return new Account(AccountId.newId(), "FF00ASHA0001", usd(openingBalance));
    }

    @Test
    void startsActiveWithItsOpeningBalance() {
        Account account = account("100.00");
        assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.balance()).isEqualTo(usd("100.00"));
        assertThat(account.openingBalance()).isEqualTo(usd("100.00"));
        assertThat(account.currency().getCurrencyCode()).isEqualTo("USD");
    }

    @Test
    void creditsAndDebitsExactly() {
        Account account = account("100.00");
        account.credit(usd("0.10"));
        account.credit(usd("0.20"));
        account.debit(usd("50.30"));
        assertThat(account.balance()).isEqualTo(usd("50.00"));
        assertThat(account.openingBalance()).isEqualTo(usd("100.00"));
    }

    @Test
    void mayBeDebitedToExactlyZero() {
        Account account = account("25.00");
        account.debit(usd("25.00"));
        assertThat(account.balance()).isEqualTo(usd("0.00"));
    }

    @Test
    void refusesAnOverdraftAndKeepsItsBalance() {
        Account account = account("100.00");
        assertThatIllegalStateException().isThrownBy(() -> account.debit(usd("100.01")))
                .withMessage("Insufficient funds in account FF00ASHA0001");
        assertThat(account.balance()).isEqualTo(usd("100.00"));
    }

    @Test
    void refusesAnotherCurrency() {
        Account account = account("100.00");
        assertThatIllegalArgumentException().isThrownBy(() -> account.credit(Money.of("1.00", "EUR")))
                .withMessage("Account FF00ASHA0001 holds USD, not EUR");
        assertThatIllegalArgumentException().isThrownBy(() -> account.debit(Money.of("1.00", "EUR")));
        assertThat(account.balance()).isEqualTo(usd("100.00"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"0.00", "-5.00"})
    void refusesZeroAndNegativeAmounts(String amount) {
        // A negative credit would be a debit that skips the funds check.
        Account account = account("100.00");
        assertThatIllegalArgumentException().isThrownBy(() -> account.credit(usd(amount)));
        assertThatIllegalArgumentException().isThrownBy(() -> account.debit(usd(amount)));
        assertThat(account.balance()).isEqualTo(usd("100.00"));
    }

    @Test
    void aFrozenAccountMovesNoMoney() {
        Account account = account("100.00");
        assertThat(account.freeze()).isTrue();
        assertThat(account.freeze()).isFalse();
        assertThat(account.canMoveMoney()).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> account.credit(usd("5.00")))
                .withMessage("Account FF00ASHA0001 is FROZEN");
        assertThatIllegalStateException().isThrownBy(() -> account.debit(usd("5.00")));
        assertThat(account.balance()).isEqualTo(usd("100.00"));
    }

    @Test
    void closesOnlyWhenEmptyAndThenMovesNoMoneyAndCannotBeFrozen() {
        Account account = account("10.00");
        assertThatIllegalStateException().isThrownBy(account::close)
                .withMessage("Account FF00ASHA0001 still holds 10.00");

        account.debit(usd("10.00"));
        assertThat(account.close()).isTrue();
        assertThat(account.close()).isFalse();
        assertThat(account.canMoveMoney()).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> account.credit(usd("1.00")))
                .withMessage("Account FF00ASHA0001 is CLOSED");
        assertThatIllegalStateException().isThrownBy(account::freeze);
        assertThat(account.status()).isEqualTo(AccountStatus.CLOSED);
    }

    @Test
    void validatesWhatItIsGiven() {
        AccountId id = AccountId.newId();
        assertThatIllegalArgumentException().isThrownBy(() -> new Account(id, "FF00ASHA0001", usd("-0.01")));
        assertThatIllegalArgumentException().isThrownBy(() -> new Account(id, " ", usd("1.00")));
        assertThatIllegalArgumentException().isThrownBy(() -> new Account(id, "F".repeat(35), usd("1.00")));
    }

    @Test
    void exposesNoWayToChangeItsStateExceptItsOperations() {
        assertThat(Arrays.stream(Account.class.getDeclaredFields())
                .filter(field -> !Modifier.isPrivate(field.getModifiers()))
                .map(Field::getName))
                .as("non-private fields").isEmpty();
        assertThat(Arrays.stream(Account.class.getMethods())
                .map(Method::getName)
                .filter(name -> name.startsWith("set")))
                .as("setters").isEmpty();
    }
}
