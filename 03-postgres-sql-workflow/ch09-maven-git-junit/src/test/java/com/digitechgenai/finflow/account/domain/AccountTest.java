package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chapter 5's rules, now reported with FinFlow's domain exceptions. Grouped with @Nested by the state the
 * account is in: each group reads as "when the account is ..., it ...".
 */
class AccountTest {

    private static final UUID ID = UUID.fromString("a0000000-0000-0000-0000-000000000001");

    private static Money usd(String amount) {
        return Money.of(amount, "USD");
    }

    private static Account account(String openingBalance) {
        return new Account(new AccountId(ID), "FF00ASHA0001", usd(openingBalance));
    }

    /** An active account moves money, exactly, and refuses what breaks its rules. */
    @Nested
    class WhenActive {

        @Test
        void startsActiveWithItsOpeningBalance() {
            Account account = account("100.00");
            assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
            assertThat(account.balance()).isEqualTo(usd("100.00"));
            assertThat(account.openingBalance()).isEqualTo(usd("100.00"));
            assertThat(account.id().value()).isEqualTo(ID);
        }


        @Test
        void creditsAndDebitsExactly() {
            Account account = account("100.00");
            account.credit(usd("0.10"));
            account.credit(usd("0.20"));
            account.debit(usd("50.30"));
            assertThat(account.balance()).isEqualTo(usd("50.00"));
        }


        @Test
        void mayBeDebitedToExactlyZero() {
            Account account = account("25.00");
            account.debit(usd("25.00"));
            assertThat(account.balance()).isEqualTo(usd("0.00"));
        }


        @Test
        void refusesAnOverdraftWithACodeAndKeepsItsBalance() {
            Account account = account("100.00");
            assertThatThrownBy(() -> account.debit(usd("100.01")))
                    .isInstanceOf(InsufficientFundsException.class)
                    .hasMessage("Account " + ID + " has insufficient funds for this transfer.")
                    .extracting("code").isEqualTo("insufficient-funds");
            assertThat(account.balance()).isEqualTo(usd("100.00"));
        }


        @Test
        void checkDebitAndCheckCreditChangeNothing() {
            Account account = account("100.00");
            account.checkDebit(usd("100.00"));
            account.checkCredit(usd("5.00"));
            assertThatThrownBy(() -> account.checkDebit(usd("100.01"))).isInstanceOf(InsufficientFundsException.class);
            assertThat(account.balance()).isEqualTo(usd("100.00"));
        }


        @Test
        void refusesAnotherCurrency() {
            Account account = account("100.00");
            assertThatThrownBy(() -> account.credit(Money.of("1.00", "EUR")))
                    .isInstanceOf(CurrencyMismatchException.class)
                    .extracting("code").isEqualTo("currency-mismatch");
            assertThatThrownBy(() -> account.debit(Money.of("1.00", "EUR"))).isInstanceOf(CurrencyMismatchException.class);
            assertThat(account.balance()).isEqualTo(usd("100.00"));
        }


        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"0.00", "-5.00"})
        void refusesZeroAndNegativeAmounts(String amount) {
            Account account = account("100.00");
            assertThatThrownBy(() -> account.credit(usd(amount)))
                    .isInstanceOf(InvalidMoneyException.class).hasMessage("Amount must be greater than zero");
            assertThatThrownBy(() -> account.debit(usd(amount))).isInstanceOf(InvalidMoneyException.class);
            assertThat(account.balance()).isEqualTo(usd("100.00"));
        }

    }

    /** A frozen or closed account moves no money. */
    @Nested
    class WhenFrozenOrClosed {

        @Test
        void aFrozenAccountMovesNoMoney() {
            Account account = account("100.00");
            assertThat(account.freeze()).isTrue();
            assertThat(account.freeze()).isFalse();
            assertThatThrownBy(() -> account.credit(usd("5.00")))
                    .isInstanceOf(AccountNotActiveException.class)
                    .hasMessage("Account " + ID + " is FROZEN and cannot be used for transfers.")
                    .extracting("code").isEqualTo("account-not-active");
            assertThatThrownBy(() -> account.debit(usd("5.00"))).isInstanceOf(AccountNotActiveException.class);
            assertThat(account.balance()).isEqualTo(usd("100.00"));
        }


        @Test
        void closesOnlyWhenEmptyAndThenMovesNoMoneyAndCannotBeFrozen() {
            Account account = account("10.00");
            assertThatThrownBy(account::close)
                    .isInstanceOf(AccountNotEmptyException.class)
                    .hasMessage("Account " + ID + " still holds money and cannot be closed.")
                    .extracting("code").isEqualTo("account-not-empty");

            account.debit(usd("10.00"));
            assertThat(account.close()).isTrue();
            assertThat(account.close()).isFalse();
            assertThatThrownBy(() -> account.credit(usd("1.00"))).isInstanceOf(AccountNotActiveException.class);
            assertThatThrownBy(account::freeze)
                    .isInstanceOf(AccountClosedException.class)
                    .extracting("code").isEqualTo("account-closed");
            assertThat(account.status()).isEqualTo(AccountStatus.CLOSED);
        }

    }

    /** Rules about the class itself, not about one account. */
    @Nested
    class Design {

        @Test
        void stillRejectsBadConstructorArgumentsAsProgrammingErrors() {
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
}
