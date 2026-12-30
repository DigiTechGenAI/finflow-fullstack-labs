package com.digitechgenai.finflow.account.application;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.InsufficientFundsException;
import com.digitechgenai.finflow.account.persistence.AccountRepository;
import com.digitechgenai.finflow.ledger.application.LedgerReconciliation;
import com.digitechgenai.finflow.ledger.application.LedgerService;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.application.TransferService;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Scenario 2, concurrent account updates. Every test ends with the reconciliation queries:
 * a concurrency strategy is only correct if the ledger and the balances still agree.
 */
@SpringBootTest
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class AccountLockingIntegrationTest {

    static final Money TEN_DOLLARS = Money.of("10.00", "USD");

    @Autowired
    TransferService transfers;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    TransferRepository transferRepository;

    @Autowired
    LedgerService ledger;

    @Autowired
    LedgerReconciliation reconciliation;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc); // Asha USD 100.00, Ben USD 100.00
    }

    @Test
    void twentyConcurrentDebitsOfTenDollarsFromOneHundredSucceedExactlyTenTimes() throws Exception {
        List<Outcome> outcomes = runConcurrently(20,
                () -> attempt(() -> FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, TEN_DOLLARS, null)));

        assertThat(outcomes).filteredOn(o -> o == Outcome.SUCCEEDED).hasSize(10);
        assertThat(outcomes).filteredOn(o -> o == Outcome.INSUFFICIENT_FUNDS).hasSize(10);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("0.00");
        assertThat(balanceOf(jdbc, BEN_USD)).isEqualByComparingTo("200.00");
        assertConsistent();
    }

    @Test
    void transfersInOppositeDirectionsDoNotDeadlockBecauseLocksAreTakenInIdOrder() throws Exception {
        List<Callable<Outcome>> work = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            work.add(() -> attempt(() -> FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, Money.of("1.00", "USD"), null)));
            work.add(() -> attempt(() -> FinflowTestData.transfer(transfers, BEN_USD, ASHA_USD, Money.of("1.00", "USD"), null)));
        }

        List<Outcome> outcomes = runConcurrently(work);

        assertThat(outcomes).containsOnly(Outcome.SUCCEEDED).hasSize(40);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
        assertThat(balanceOf(jdbc, BEN_USD)).isEqualByComparingTo("100.00");
        assertConsistent();
    }

    @Test
    void theVersionColumnDetectsAnUpdateMadeAfterWeReadTheRow() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        TransactionTemplate other = new TransactionTemplate(transactionManager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> outer.executeWithoutResult(status -> {
            Account mine = accountRepository.findById(ASHA_USD).orElseThrow();      // reads version 0
            other.executeWithoutResult(s -> accountRepository.findById(ASHA_USD)   // separate transaction
                    .orElseThrow().credit(Money.of("5.00", "USD")));                // commits version 1
            mine.credit(Money.of("7.00", "USD")); // UPDATE ... WHERE id = ? AND version = 0 matches no row
        })).isInstanceOf(ObjectOptimisticLockingFailureException.class);

        // The second writer lost, loudly. Without @Version it would have silently overwritten the first.
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("105.00");
    }

    @Test
    void withoutARowLockTheVersionColumnStillProtectsTheMoneyButWastesWork() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        List<Outcome> outcomes = runConcurrently(20, () -> attempt(() -> tx.execute(status -> {
            // Same steps as TransferService, but plain findById instead of SELECT ... FOR UPDATE.
            Account source = accountRepository.findById(ASHA_USD).orElseThrow();
            Account destination = accountRepository.findById(BEN_USD).orElseThrow();
            source.debit(TEN_DOLLARS);
            destination.credit(TEN_DOLLARS);
            Transfer transfer = transferRepository.save(
                    Transfer.completed(FinflowTestData.ASHA, IdempotencyKey.of(UUID.randomUUID().toString()),
                            "optimistic-only-comparison", ASHA_USD, BEN_USD, TEN_DOLLARS, null,
                            java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
            ledger.recordTransfer(transfer.id(), ASHA_USD, BEN_USD, TEN_DOLLARS, transfer.createdAt());
            return transfer;
        })));

        long succeeded = outcomes.stream().filter(o -> o == Outcome.SUCCEEDED).count();
        long conflicts = outcomes.stream().filter(o -> o == Outcome.VERSION_CONFLICT).count();
        System.out.printf("Optimistic only: %d succeeded, %d version conflicts, %d insufficient funds%n",
                succeeded, conflicts, outcomes.stream().filter(o -> o == Outcome.INSUFFICIENT_FUNDS).count());

        assertThat(outcomes).doesNotContain(Outcome.UNEXPECTED);
        assertThat(succeeded).isBetween(1L, 10L);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo(String.valueOf(100 - 10 * succeeded));
        assertConsistent();
    }

    private void assertConsistent() {
        assertThat(reconciliation.findBalanceMismatches()).isEmpty();
        assertThat(reconciliation.findUnbalancedTransfers()).isEmpty();
    }

    enum Outcome { SUCCEEDED, INSUFFICIENT_FUNDS, VERSION_CONFLICT, UNEXPECTED }

    private static Outcome attempt(Runnable work) {
        try {
            work.run();
            return Outcome.SUCCEEDED;
        } catch (InsufficientFundsException ex) {
            return Outcome.INSUFFICIENT_FUNDS;
        } catch (ObjectOptimisticLockingFailureException ex) {
            return Outcome.VERSION_CONFLICT;
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            return Outcome.UNEXPECTED;
        }
    }

    private static List<Outcome> runConcurrently(int copies, Callable<Outcome> task) throws Exception {
        List<Callable<Outcome>> work = new ArrayList<>();
        for (int i = 0; i < copies; i++) {
            work.add(task);
        }
        return runConcurrently(work);
    }

    /** Starts every task at the same moment, so they really compete for the rows. */
    private static List<Outcome> runConcurrently(List<Callable<Outcome>> work)
            throws InterruptedException, ExecutionException {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(work.size())) {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (Callable<Outcome> task : work) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                outcomes.add(future.get());
            }
            return outcomes;
        }
    }
}
