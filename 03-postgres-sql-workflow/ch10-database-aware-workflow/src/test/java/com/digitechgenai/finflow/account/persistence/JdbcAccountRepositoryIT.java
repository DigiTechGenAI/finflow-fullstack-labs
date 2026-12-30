package com.digitechgenai.finflow.account.persistence;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.persistence.Migrations;
import com.digitechgenai.finflow.persistence.Transactions;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.testsupport.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcAccountRepositoryIT {

    private static HikariDataSource dataSource;
    private final JdbcAccountRepository accounts = new JdbcAccountRepository();

    @BeforeAll
    static void connect() {
        dataSource = TestDatabase.dataSource(2);
    }

    @AfterAll
    static void close() {
        dataSource.close();
    }

    @BeforeEach
    void seededDatabase() throws Exception {
        TestDatabase.emptySchema(dataSource);
        Migrations.migrate(dataSource, true);
    }

    @Test
    void readsAnAccountWithExactAmountsAtTheCurrencysScale() throws Exception {
        Account asha = Transactions.inTransaction(dataSource, c -> accounts.findByNumber(c, "FF00ASHA0001")).orElseThrow();

        assertThat(asha.id()).isEqualTo(new AccountId(TestDatabase.ASHA_USD));
        assertThat(asha.status()).isEqualTo(AccountStatus.ACTIVE);
        // Stored as numeric(19,4): 5000.0000. Read back as Money at USD's scale, exactly.
        assertThat(asha.balance()).isEqualTo(Money.of("5000.00", "USD"));
        assertThat(asha.balance().amount().scale()).isEqualTo(2);
    }

    @Test
    void anUnknownAccountNumberIsEmptyNotAnError() throws Exception {
        Optional<Account> found = Transactions.inTransaction(dataSource, c -> accounts.findByNumber(c, "FF00NOPE0001"));

        assertThat(found).isEmpty();
    }

    @Test
    void inputThatLooksLikeSqlIsOnlyEverAValue() throws Exception {
        Optional<Account> found = Transactions.inTransaction(dataSource,
                c -> accounts.findByNumber(c, "' or '1'='1"));

        assertThat(found).isEmpty();
    }

    @Test
    void aStoredAmountWithMoreDigitsThanTheCurrencyHasIsRefusedNotRounded() throws Exception {
        TestDatabase.execute(dataSource,
                "update account set balance = 5000.0050 where account_number = 'FF00ASHA0001'");

        assertThatThrownBy(() -> Transactions.inTransaction(dataSource, c -> accounts.findByNumber(c, "FF00ASHA0001")))
                .isInstanceOf(InvalidMoneyException.class)
                .hasMessageContaining("5000.0050");
    }

    @Test
    void updatingABalanceWritesItExactlyAndCountsTheVersion() throws Exception {
        Transactions.inTransaction(dataSource, c -> {
            Account asha = accounts.lockById(c, new AccountId(TestDatabase.ASHA_USD)).orElseThrow();
            asha.debit(Money.of("0.10", "USD"));
            accounts.updateBalance(c, asha);
            return null;
        });

        assertThat(TestDatabase.balance(dataSource, TestDatabase.ASHA_USD)).isEqualByComparingTo("4999.90");
        assertThat(TestDatabase.count(dataSource, "account where version = 1")).isEqualTo(1);
    }
}
