package com.digitechgenai.finflow.transfer.application;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.persistence.JdbcLedgerRepository;
import com.digitechgenai.finflow.persistence.Migrations;
import com.digitechgenai.finflow.persistence.Transactions;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.testsupport.TestDatabase;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import static com.digitechgenai.finflow.testsupport.TestDatabase.ASHA_EUR;
import static com.digitechgenai.finflow.testsupport.TestDatabase.ASHA_USD;
import static com.digitechgenai.finflow.testsupport.TestDatabase.BEN_USD;
import static com.digitechgenai.finflow.testsupport.TestDatabase.balance;
import static com.digitechgenai.finflow.testsupport.TestDatabase.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcTransferServiceIT {

    private static HikariDataSource dataSource;
    private JdbcTransferService service;

    @BeforeAll
    static void connect() {
        dataSource = TestDatabase.dataSource(10);
    }

    @AfterAll
    static void close() {
        dataSource.close();
    }

    @BeforeEach
    void seededDatabase() throws Exception {
        TestDatabase.emptySchema(dataSource);
        Migrations.migrate(dataSource, true);
        service = new JdbcTransferService(dataSource, Clock.systemUTC());
    }

    private static TransferRequest request(UUID from, UUID to, String amount, String currency) {
        return new TransferRequest(new AccountId(from), new AccountId(to), Money.of(amount, currency));
    }

    private static List<?> reconciliationProblems() throws Exception {
        return Transactions.inTransaction(dataSource, new JdbcLedgerRepository()::reconcile);
    }

    @Test
    void aCompletedTransferWritesOneTransferTwoEntriesAndBothBalances() throws Exception {
        UUID id = UUID.randomUUID();

        TransferOutcome outcome = service.transfer(id, request(ASHA_USD, BEN_USD, "25.00", "USD"));

        assertThat(outcome).isInstanceOf(TransferOutcome.Completed.class);
        assertThat(count(dataSource, "transfer")).isEqualTo(1);
        assertThat(count(dataSource, "ledger_entry where transfer_id = '" + id + "'")).isEqualTo(2);
        assertThat(balance(dataSource, ASHA_USD)).isEqualByComparingTo("4975.00");
        assertThat(balance(dataSource, BEN_USD)).isEqualByComparingTo("1025.00");
        assertThat(reconciliationProblems()).isEmpty();
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("insufficient funds", request(BEN_USD, ASHA_USD, "1000.01", "USD"), "", "insufficient-funds"),
                Arguments.of("currency mismatch", request(ASHA_USD, ASHA_EUR, "5.00", "USD"), "", "currency-mismatch"),
                Arguments.of("frozen destination", request(ASHA_USD, BEN_USD, "5.00", "USD"),
                        "update account set status = 'FROZEN' where id = '" + BEN_USD + "'", "account-not-active"),
                Arguments.of("unknown account", request(ASHA_USD, UUID.randomUUID(), "5.00", "USD"), "", "account-not-found"),
                Arguments.of("same account", request(ASHA_USD, ASHA_USD, "5.00", "USD"), "", "same-account-transfer"),
                Arguments.of("zero amount", request(ASHA_USD, BEN_USD, "0.00", "USD"), "", "Transfer amount must be greater than zero"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    void aRefusedTransferChangesNothing(String label, TransferRequest request, String setup, String expected)
            throws Exception {
        if (!setup.isEmpty()) {
            TestDatabase.execute(dataSource, setup);
        }

        TransferOutcome outcome = service.transfer(UUID.randomUUID(), request);

        String reason = switch (outcome) {
            case TransferOutcome.Refused refused -> refused.code();
            case TransferOutcome.NotFound notFound -> notFound.code();
            case TransferOutcome.Invalid invalid -> invalid.message();
            case TransferOutcome.Completed completed -> "completed";
        };
        assertThat(reason).isEqualTo(expected);
        assertThat(count(dataSource, "transfer")).isZero();
        assertThat(count(dataSource, "ledger_entry")).isZero();
        assertThat(balance(dataSource, ASHA_USD)).isEqualByComparingTo("5000.00");
        assertThat(balance(dataSource, BEN_USD)).isEqualByComparingTo("1000.00");
    }

    @Test
    void aFailureAfterTheDebitRollsBackEveryWrite() throws Exception {
        var crashing = new JdbcTransferService(dataSource, Clock.systemUTC(), transferId -> {
            throw new IllegalStateException("simulated crash between debit and credit");
        });

        assertThatThrownBy(() -> crashing.transfer(UUID.randomUUID(), request(ASHA_USD, BEN_USD, "25.00", "USD")))
                .hasMessage("simulated crash between debit and credit");

        // The transfer row, the debit entry and the debited balance had been written. The rollback took them all.
        assertThat(count(dataSource, "transfer")).isZero();
        assertThat(count(dataSource, "ledger_entry")).isZero();
        assertThat(balance(dataSource, ASHA_USD)).isEqualByComparingTo("5000.00");
        assertThat(balance(dataSource, BEN_USD)).isEqualByComparingTo("1000.00");
    }

    @Test
    void theSameTransferIdTwiceIsRefusedAndChangesNothing() throws Exception {
        UUID id = UUID.randomUUID();
        service.transfer(id, request(ASHA_USD, BEN_USD, "25.00", "USD"));

        TransferOutcome retry = service.transfer(id, request(ASHA_USD, BEN_USD, "25.00", "USD"));

        assertThat(retry).isEqualTo(new TransferOutcome.Refused(request(ASHA_USD, BEN_USD, "25.00", "USD"), "duplicate-transfer"));
        assertThat(count(dataSource, "transfer")).isEqualTo(1);
        assertThat(count(dataSource, "ledger_entry")).isEqualTo(2);
        assertThat(balance(dataSource, ASHA_USD)).isEqualByComparingTo("4975.00");
    }

    @Test
    @Timeout(60)
    void twoConcurrentAttemptsWithTheSameIdMoveTheMoneyOnce() throws Exception {
        UUID id = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        Callable<TransferOutcome> attempt = () -> {
            start.await();
            return service.transfer(id, request(ASHA_USD, BEN_USD, "25.00", "USD"));
        };
        List<TransferOutcome> outcomes = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<TransferOutcome> first = pool.submit(attempt);
            Future<TransferOutcome> second = pool.submit(attempt);
            start.countDown();
            outcomes.add(first.get());
            outcomes.add(second.get());
        }

        assertThat(outcomes).filteredOn(TransferOutcome.Completed.class::isInstance).hasSize(1);
        assertThat(outcomes).filteredOn(o -> o instanceof TransferOutcome.Refused r && r.code().equals("duplicate-transfer"))
                .hasSize(1);
        assertThat(balance(dataSource, ASHA_USD)).isEqualByComparingTo("4975.00");
    }

    @Test
    @Timeout(120)
    void concurrentTransfersInBothDirectionsNeitherDeadlockNorLoseAnUpdate() throws Exception {
        int threads = 8;
        int transfersPerThread = 50;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<TransferOutcome>>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int t = 0; t < threads; t++) {
                boolean ashaToBen = t % 2 == 0;
                results.add(pool.submit(() -> {
                    start.await();
                    List<TransferOutcome> outcomes = new ArrayList<>();
                    for (int i = 0; i < transfersPerThread; i++) {
                        outcomes.add(ashaToBen
                                ? service.transfer(UUID.randomUUID(), request(ASHA_USD, BEN_USD, "1.00", "USD"))
                                : service.transfer(UUID.randomUUID(), request(BEN_USD, ASHA_USD, "1.00", "USD")));
                    }
                    return outcomes;
                }));
            }
            start.countDown();
            for (var result : results) {
                assertThat(result.get()).allMatch(TransferOutcome.Completed.class::isInstance);
            }
        }

        // Equal traffic both ways: the balances end where they started, and nothing was lost on the way.
        assertThat(count(dataSource, "transfer")).isEqualTo(threads * transfersPerThread);
        assertThat(count(dataSource, "ledger_entry")).isEqualTo(2L * threads * transfersPerThread);
        assertThat(balance(dataSource, ASHA_USD)).isEqualByComparingTo("5000.00");
        assertThat(balance(dataSource, BEN_USD)).isEqualByComparingTo("1000.00");
        assertThat(reconciliationProblems()).isEmpty();
    }

    @Test
    void aStatementPagesNewestFirstWithoutGapsOrRepeats() throws Exception {
        for (int i = 1; i <= 5; i++) {
            service.transfer(UUID.randomUUID(), request(ASHA_USD, BEN_USD, i + ".00", "USD"));
        }
        var ledger = new JdbcLedgerRepository();
        List<String> amounts = new ArrayList<>();
        Optional<UUID> before = Optional.empty();
        int pages = 0;
        do {
            Optional<UUID> cursor = before;
            var page = Transactions.inTransaction(dataSource, c -> ledger.statement(c, new AccountId(ASHA_USD), 2, cursor));
            page.lines().forEach(line -> amounts.add(line.amount().toPlainString()));
            before = page.nextBefore();
            pages++;
        } while (before.isPresent());

        assertThat(pages).isEqualTo(3);
        assertThat(amounts).containsExactly("5.00", "4.00", "3.00", "2.00", "1.00");
    }

    @Test
    void reconciliationFindsABalanceSomeoneChangedByHand() throws Exception {
        service.transfer(UUID.randomUUID(), request(ASHA_USD, BEN_USD, "25.00", "USD"));
        TestDatabase.execute(dataSource, "update account set balance = balance + 0.01 where id = '" + BEN_USD + "'");

        var problems = Transactions.inTransaction(dataSource, new JdbcLedgerRepository()::reconcile);

        assertThat(problems).singleElement().satisfies(problem -> {
            assertThat(problem.problem()).isEqualTo("balance-mismatch");
            assertThat(problem.subject()).isEqualTo(BEN_USD);
            assertThat(problem.detail()).isEqualTo("balance 1025.0100, but opening + credits - debits = 1025.0000");
        });
    }
}
