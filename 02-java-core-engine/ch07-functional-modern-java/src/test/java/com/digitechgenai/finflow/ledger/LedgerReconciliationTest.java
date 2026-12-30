package com.digitechgenai.finflow.ledger;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/** AC4: a thousand transfers, some refused, and the books still balance. */
class LedgerReconciliationTest {

    @Test
    void aThousandTransfersWithRefusalsLeaveTheLedgerConsistentAndTheMoneyConserved() {
        InMemoryLedger ledger = InMemoryLedgerTest.ledgerWithThreeAccounts();
        List<AccountId> ids = List.of(InMemoryLedgerTest.ASHA_USD, InMemoryLedgerTest.BEN_USD, InMemoryLedgerTest.ASHA_EUR);
        Money usdBefore = ledger.account(ids.get(0)).balance().plus(ledger.account(ids.get(1)).balance());
        Random random = new Random(20261218);   // fixed seed: the same run every time

        int done = 0;
        int refused = 0;
        for (int i = 0; i < 1000; i++) {
            AccountId from = ids.get(random.nextInt(ids.size()));
            AccountId to = ids.get(random.nextInt(ids.size()));
            String currency = random.nextInt(10) == 0 ? "EUR" : "USD";
            String amount = BigDecimal.valueOf(1 + random.nextInt(5_000), 2).toPlainString();   // 0.01 to 50.00
            try {
                ledger.transfer(from, to, Money.of(amount, currency));
                done++;
            } catch (BusinessRuleViolationException expected) {
                refused++;
            }
        }

        assertThat(done).as("transfers made").isGreaterThan(100);
        assertThat(refused).as("transfers refused").isGreaterThan(100);
        assertThat(ledger.entries()).hasSize(2 * done);
        assertThat(ledger.reconcile()).isEmpty();
        Money usdAfter = ledger.account(ids.get(0)).balance().plus(ledger.account(ids.get(1)).balance());
        assertThat(usdAfter).isEqualTo(usdBefore);
        assertThat(ledger.account(ids.get(2)).balance()).isEqualTo(Money.of("50.00", "EUR"));
    }
}
