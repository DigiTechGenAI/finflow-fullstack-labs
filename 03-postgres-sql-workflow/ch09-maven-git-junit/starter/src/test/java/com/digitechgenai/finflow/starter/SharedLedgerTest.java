package com.digitechgenai.finflow.starter;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

/** STARTER: one ledger for the whole class, "to save setting it up three times". */
class SharedLedgerTest {

    private static final AccountId ASHA = AccountId.parse("a0000000-0000-0000-0000-000000000001");
    private static final AccountId BEN = AccountId.parse("b0000000-0000-0000-0000-000000000001");
    private static InMemoryLedger ledger;

    @BeforeAll
    static void openAccounts() {
        ledger = new InMemoryLedger(Clock.systemUTC());
        ledger.open(new Account(ASHA, "FF00ASHA0001", Money.of("100.00", "USD")));
        ledger.open(new Account(BEN, "FF00BEN00001", Money.of("20.00", "USD")));
    }

    @Test
    void aTransferMovesTheMoney() {
        ledger.transfer(ASHA, BEN, Money.of("25.00", "USD"));
        assertThat(ledger.account(ASHA).balance()).isEqualTo(Money.of("75.00", "USD"));
    }

    @Test
    void accountsStartWithTheirOpeningBalance() {
        assertThat(ledger.account(ASHA).balance()).isEqualTo(Money.of("100.00", "USD"));
        assertThat(ledger.account(BEN).balance()).isEqualTo(Money.of("20.00", "USD"));
    }

    @Test
    void theLedgerStartsEmpty() {
        assertThat(ledger.entries()).isEmpty();
    }
}
