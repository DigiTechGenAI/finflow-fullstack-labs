package com.digitechgenai.finflow.shared.transaction;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.persistence.AccountRepository;
import com.digitechgenai.finflow.shared.money.Money;

/**
 * Learning tests: they pin down how Spring's {@code @Transactional} proxy behaves, so that a
 * framework upgrade that changed it would fail here rather than in production.
 */
@SpringBootTest
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class, TransactionBoundaryLearningIntegrationTest.Examples.class })
@ActiveProfiles("test")
class TransactionBoundaryLearningIntegrationTest {

    @Autowired
    BoundaryExamples examples;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
    }

    @Test
    void aCallThroughTheProxyStartsATransactionButSelfInvocationDoesNot() {
        assertThat(examples.reportsTransaction()).isTrue();
        assertThat(examples.callsItselfInternally()).isFalse();
    }

    @Test
    void aCheckedExceptionCommitsByDefault() {
        assertThatThrownBy(() -> examples.creditThenThrowChecked(ASHA_USD))
                .isInstanceOf(PaymentFileException.class);

        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("101.00"); // committed!
    }

    @Test
    void rollbackForMakesACheckedExceptionRollBack() {
        assertThatThrownBy(() -> examples.creditThenThrowCheckedWithRollbackFor(ASHA_USD))
                .isInstanceOf(PaymentFileException.class);

        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Examples {

        @Bean
        BoundaryExamples boundaryExamples(AccountRepository accounts) {
            return new BoundaryExamples(accounts);
        }
    }

    static class PaymentFileException extends Exception {
        PaymentFileException(String message) {
            super(message);
        }
    }

    static class BoundaryExamples {

        private final AccountRepository accounts;

        BoundaryExamples(AccountRepository accounts) {
            this.accounts = accounts;
        }

        @Transactional
        public boolean reportsTransaction() {
            return TransactionSynchronizationManager.isActualTransactionActive();
        }

        /** Not annotated: calls the annotated method on {@code this}, bypassing the proxy. */
        public boolean callsItselfInternally() {
            return reportsTransaction();
        }

        @Transactional
        public void creditThenThrowChecked(UUID accountId) throws PaymentFileException {
            accounts.findById(accountId).orElseThrow().credit(Money.of("1.00", "USD"));
            throw new PaymentFileException("Could not write the payment file");
        }

        @Transactional(rollbackFor = Exception.class)
        public void creditThenThrowCheckedWithRollbackFor(UUID accountId) throws PaymentFileException {
            accounts.findById(accountId).orElseThrow().credit(Money.of("1.00", "USD"));
            throw new PaymentFileException("Could not write the payment file");
        }
    }
}
