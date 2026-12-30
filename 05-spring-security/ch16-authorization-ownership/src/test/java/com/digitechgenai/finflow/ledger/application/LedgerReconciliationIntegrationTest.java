package com.digitechgenai.finflow.ledger.application;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;

import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.application.AccountService;
import com.digitechgenai.finflow.ledger.application.LedgerReconciliation.BalanceMismatch;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.application.TransferService;
import com.digitechgenai.finflow.transfer.domain.Transfer;

/** Chapter 12's reconciliation and propagation tests, carried with the code they protect. */
@SpringBootTest
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class LedgerReconciliationIntegrationTest {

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
    void reconciliationFindsABalanceChangedOutsideTheLedger() {
        FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, Money.of("30.00", "USD"), null);
        jdbc.update("update account set balance = balance + 5 where id = ?", BEN_USD);

        assertThat(reconciliation.findBalanceMismatches())
                .containsExactly(new BalanceMismatch(BEN_USD, new BigDecimal("135.0000"), new BigDecimal("130.0000")));
    }

    @Test
    void reconciliationFindsATransferWithAMissingLedgerEntry() {
        Transfer transfer = FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, Money.of("30.00", "USD"), null);
        jdbc.update("delete from ledger_entry where transfer_id = ? and direction = 'CREDIT'", transfer.id());

        assertThat(reconciliation.findUnbalancedTransfers()).containsExactly(transfer.id());
    }

    @Test
    void lockingOutsideATransactionFailsInsteadOfSilentlyProtectingNothing() {
        assertThatThrownBy(() -> accounts.lockForTransfer(ASHA_USD, BEN_USD))
                .isInstanceOf(IllegalTransactionStateException.class)
                .hasMessageContaining("mandatory");
    }
}
