package com.digitechgenai.finflow.transfer.application;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_EUR;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.application.AccountService;
import com.digitechgenai.finflow.account.domain.AccountNotActiveException;
import com.digitechgenai.finflow.account.domain.CurrencyMismatchException;
import com.digitechgenai.finflow.account.domain.InsufficientFundsException;
import com.digitechgenai.finflow.ledger.application.LedgerReconciliation;
import com.digitechgenai.finflow.ledger.application.LedgerReconciliation.BalanceMismatch;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;
import com.digitechgenai.finflow.transfer.domain.Transfer;

@SpringBootTest
@Import(PostgresTestcontainersConfig.class)
@ActiveProfiles("test")
class TransferServiceIntegrationTest {

    @Autowired
    TransferService transfers;

    @Autowired
    AccountService accounts;

    @Autowired
    LedgerReconciliation reconciliation;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
    }

    @Test
    void aTransferMovesMoneyAndWritesOneBalancedPairOfLedgerEntries() {
        Transfer transfer = transfers.transfer(ASHA_USD, BEN_USD, Money.of("30.00", "USD"), "Rent share");

        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("70.00");
        assertThat(balanceOf(jdbc, BEN_USD)).isEqualByComparingTo("130.00");
        List<String> entries = jdbc.queryForList(
                "select direction || ' ' || amount from ledger_entry where transfer_id = ? order by direction",
                String.class, transfer.id());
        assertThat(entries).containsExactly("CREDIT 30.0000", "DEBIT 30.0000");
        assertThat(reconciliation.findBalanceMismatches()).isEmpty();
        assertThat(reconciliation.findUnbalancedTransfers()).isEmpty();
    }

    @Test
    void aRuleBrokenAfterTheDebitRollsBackEverything() {
        jdbc.update("update account set status = 'FROZEN' where id = ?", BEN_USD);

        // The source is debited in memory first; the frozen destination then throws.
        assertThatThrownBy(() -> transfers.transfer(ASHA_USD, BEN_USD, Money.of("30.00", "USD"), null))
                .isInstanceOf(AccountNotActiveException.class);

        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
        assertThat(count(jdbc, "transfer")).isZero();
        assertThat(count(jdbc, "ledger_entry")).isZero();
    }

    @Test
    void insufficientFundsAndCurrencyMismatchWriteNothing() {
        assertThatThrownBy(() -> transfers.transfer(ASHA_USD, BEN_USD, Money.of("100.01", "USD"), null))
                .isInstanceOf(InsufficientFundsException.class);
        assertThatThrownBy(() -> transfers.transfer(ASHA_EUR, BEN_USD, Money.of("10.00", "EUR"), null))
                .isInstanceOf(CurrencyMismatchException.class);

        assertThat(count(jdbc, "transfer")).isZero();
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
        assertThat(balanceOf(jdbc, ASHA_EUR)).isEqualByComparingTo("50.00");
    }

    @Test
    void aTransferToTheSameAccountIsRejectedBeforeAnyLockIsTaken() {
        assertThatThrownBy(() -> transfers.transfer(ASHA_USD, ASHA_USD, Money.of("1.00", "USD"), null))
                .isInstanceOf(SameAccountTransferException.class);
    }

    @Test
    void lockingOutsideATransactionFailsInsteadOfSilentlyProtectingNothing() {
        assertThatThrownBy(() -> accounts.lockForTransfer(ASHA_USD, BEN_USD))
                .isInstanceOf(IllegalTransactionStateException.class)
                .hasMessageContaining("mandatory");
    }

    @Test
    void reconciliationFindsABalanceChangedOutsideTheLedger() {
        transfers.transfer(ASHA_USD, BEN_USD, Money.of("30.00", "USD"), null);
        // A "quick fix" run directly against the database, bypassing the ledger.
        jdbc.update("update account set balance = balance + 5 where id = ?", BEN_USD);

        assertThat(reconciliation.findBalanceMismatches())
                .containsExactly(new BalanceMismatch(BEN_USD, new BigDecimal("135.0000"), new BigDecimal("130.0000")));
    }

    @Test
    void reconciliationFindsATransferWithAMissingLedgerEntry() {
        Transfer transfer = transfers.transfer(ASHA_USD, BEN_USD, Money.of("30.00", "USD"), null);
        jdbc.update("delete from ledger_entry where transfer_id = ? and direction = 'CREDIT'", transfer.id());

        List<UUID> unbalanced = reconciliation.findUnbalancedTransfers();

        assertThat(unbalanced).containsExactly(transfer.id());
    }
}
