package com.digitechgenai.finflow.account.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.digitechgenai.finflow.shared.money.Money;

class AccountTest {

    private static final UUID OWNER = UUID.randomUUID();

    private static Account account(String balance, AccountStatus status) {
        return new Account(UUID.randomUUID(), OWNER, "FF-TEST", Money.of(balance, "USD"), status);
    }

    @Test
    void debitReducesTheBalance() {
        Account account = account("100.00", AccountStatus.ACTIVE);

        account.debit(Money.of("40.00", "USD"));

        assertThat(account.balance()).isEqualTo(Money.of("60.00", "USD"));
    }

    @Test
    void debitOfTheExactBalanceIsAllowed() {
        Account account = account("100.00", AccountStatus.ACTIVE);

        account.debit(Money.of("100.00", "USD"));

        assertThat(account.balance()).isEqualTo(Money.of("0.00", "USD"));
    }

    @Test
    void debitBeyondTheBalanceIsRejectedAndLeavesTheBalanceUnchanged() {
        Account account = account("100.00", AccountStatus.ACTIVE);

        assertThatThrownBy(() -> account.debit(Money.of("100.01", "USD")))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(account.balance()).isEqualTo(Money.of("100.00", "USD"));
    }

    @Test
    void frozenAccountsCannotBeDebitedOrCredited() {
        Account account = account("100.00", AccountStatus.FROZEN);

        assertThatThrownBy(() -> account.debit(Money.of("1.00", "USD")))
                .isInstanceOf(AccountNotActiveException.class);
        assertThatThrownBy(() -> account.credit(Money.of("1.00", "USD")))
                .isInstanceOf(AccountNotActiveException.class);
    }

    @Test
    void currencyMustMatchTheAccount() {
        Account account = account("100.00", AccountStatus.ACTIVE);

        assertThatThrownBy(() -> account.debit(Money.of("1.00", "EUR")))
                .isInstanceOf(CurrencyMismatchException.class);
    }

    @Test
    void ownershipIsCheckedByCustomerId() {
        Account account = account("1.00", AccountStatus.ACTIVE);

        assertThat(account.isOwnedBy(OWNER)).isTrue();
        assertThat(account.isOwnedBy(UUID.randomUUID())).isFalse();
    }
}
