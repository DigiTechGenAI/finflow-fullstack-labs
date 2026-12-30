package com.digitechgenai.finflow.transfer;

import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.ledger.application.LedgerReconciliation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Full application context with real PostgreSQL. Requests go through the complete Spring MVC
 * pipeline (filters, validation, exception handling, transactions) via MockMvc; only the TCP
 * socket is simulated. These tests prove the guarantees the chapter promises, which mocks cannot.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class TransferApiIntegrationTest {

    static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    static final UUID BEN = UUID.fromString("22222222-2222-4222-8222-222222222222");
    static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    static final UUID ASHA_EUR = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000002");
    static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");
    static final UUID BEN_EUR = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000002");

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    LedgerReconciliation reconciliation;

    @BeforeEach
    void resetData() {
        jdbc.execute("truncate audit_event, ledger_entry, transfer, account, customer cascade");
        // external_subject links each customer to the Keycloak user in their token (Chapter 15).
        jdbc.update("""
                insert into customer (id, external_subject, full_name, branch_code)
                values (?, ?, 'Asha Verma', 'BR-EAST'), (?, ?, 'Ben Carter', 'BR-WEST')""",
                ASHA, FinflowTestData.ASHA_SUBJECT, BEN, FinflowTestData.BEN_SUBJECT);
        insertAccount(ASHA_USD, ASHA, "FF00ASHA0001", "USD", "100.00");
        insertAccount(ASHA_EUR, ASHA, "FF00ASHA0002", "EUR", "50.00");
        insertAccount(BEN_USD, BEN, "FF00BENC0001", "USD", "100.00");
        insertAccount(BEN_EUR, BEN, "FF00BENC0002", "EUR", "0.00");
    }

    @Test
    void transferMovesMoneyAndWritesBalancedLedgerEntries() throws Exception {
        MockHttpServletResponse response = transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "30.00", "USD");

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getHeader("Idempotent-Replayed")).isEqualTo("false");
        JsonNode body = json.readTree(response.getContentAsString());
        assertThat(body.get("amount").asString()).isEqualTo("30.00");
        assertThat(response.getHeader("Location"))
                .endsWith("/api/v1/transfers/" + body.get("id").asString());

        assertThat(balance(ASHA_USD)).isEqualByComparingTo("70.00");
        assertThat(balance(BEN_USD)).isEqualByComparingTo("130.00");
        assertThat(ledgerNet(UUID.fromString(body.get("id").asString()))).isEqualByComparingTo("0");
    }

    @Test
    void retryWithSameKeyReplaysTheOriginalResultWithoutMovingMoneyTwice() throws Exception {
        String key = newKey();

        MockHttpServletResponse first = transfer(ASHA, key, ASHA_USD, BEN_USD, "30.00", "USD");
        MockHttpServletResponse retry = transfer(ASHA, key, ASHA_USD, BEN_USD, "30.00", "USD");

        assertThat(retry.getStatus()).isEqualTo(201);
        assertThat(retry.getHeader("Idempotent-Replayed")).isEqualTo("true");
        // The replay must be indistinguishable from the original response, timestamp included.
        assertThat(retry.getContentAsString()).isEqualTo(first.getContentAsString());
        assertThat(idOf(retry))
                .isEqualTo(idOf(first));
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("70.00");
        assertThat(count("transfer")).isEqualTo(1);
        assertThat(count("ledger_entry")).isEqualTo(2);
    }

    @Test
    void sameKeyWithDifferentPayloadIsRejectedWith422() throws Exception {
        String key = newKey();
        transfer(ASHA, key, ASHA_USD, BEN_USD, "30.00", "USD");

        MockHttpServletResponse reused = transfer(ASHA, key, ASHA_USD, BEN_USD, "31.00", "USD");

        assertThat(reused.getStatus()).isEqualTo(422);
        assertThat(problemType(reused)).endsWith("/idempotency-key-reused");
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("70.00");
    }

    @Test
    void insufficientFundsIsRejectedAndNothingIsWritten() throws Exception {
        MockHttpServletResponse response = transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "100.01", "USD");

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(problemType(response)).endsWith("/insufficient-funds");
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("100.00");
        assertThat(count("transfer")).isZero();
        assertThat(count("ledger_entry")).isZero();
    }

    @Test
    void amountAboveTheSingleTransferLimitIsRejectedAndNothingIsWritten() throws Exception {
        MockHttpServletResponse response = transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "10000.01", "USD");

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(problemType(response)).endsWith("/transfer-limit-exceeded");
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("100.00");
        assertThat(count("transfer")).isZero();
        assertThat(count("ledger_entry")).isZero();
    }

    @Test
    void currencyWithoutAConfiguredLimitIsNotSupported() throws Exception {
        MockHttpServletResponse response = transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "10.00", "GBP");

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(problemType(response)).endsWith("/currency-not-supported");
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("100.00");
    }

    @Test
    void currencyMismatchIsRejected() throws Exception {
        MockHttpServletResponse response = transfer(ASHA, newKey(), ASHA_EUR, BEN_USD, "10.00", "EUR");

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(problemType(response)).endsWith("/currency-mismatch");
        assertThat(balance(ASHA_EUR)).isEqualByComparingTo("50.00");
    }

    @Test
    void customerCannotSpendFromSomeoneElsesAccount() throws Exception {
        // Ben tries to move money out of Asha's account.
        MockHttpServletResponse response = transfer(BEN, newKey(), ASHA_USD, BEN_USD, "10.00", "USD");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(problemType(response)).endsWith("/account-not-found");
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("100.00");
    }

    @Test
    void customerCannotReadSomeoneElsesTransfer() throws Exception {
        MockHttpServletResponse created = transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "10.00", "USD");
        String transferId = idOf(created);

        MockHttpServletResponse asOwner = get(ASHA, "/api/v1/transfers/" + transferId);
        MockHttpServletResponse asOther = get(BEN, "/api/v1/transfers/" + transferId);

        assertThat(asOwner.getStatus()).isEqualTo(200);
        assertThat(asOther.getStatus()).isEqualTo(404);
    }

    @Test
    void concurrentTransfersNeverOverspend() throws Exception {
        // 20 parallel requests of 10.00 against a balance of 100.00: exactly 10 may succeed.
        List<MockHttpServletResponse> responses = runConcurrently(20,
                i -> transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "10.00", "USD"));

        assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(10);
        assertThat(responses).filteredOn(r -> r.getStatus() == 422).hasSize(10);
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("0.00");
        assertThat(balance(BEN_USD)).isEqualByComparingTo("200.00");
        assertThat(count("ledger_entry")).isEqualTo(20);
        assertLedgerConsistent();             // Chapter 12's reconciliation queries
    }

    @Test
    void concurrentDuplicatesWithTheSameKeyCreateExactlyOneTransfer() throws Exception {
        String key = newKey();

        List<MockHttpServletResponse> responses = runConcurrently(10,
                i -> transfer(ASHA, key, ASHA_USD, BEN_USD, "25.00", "USD"));

        assertThat(responses).allSatisfy(r -> assertThat(r.getStatus()).isEqualTo(201));
        assertThat(responses).filteredOn(r -> String.valueOf(r.getHeader("Idempotent-Replayed")).equals("false"))
                .hasSize(1);
        assertThat(responses).extracting(this::idOf).containsOnly(idOf(responses.getFirst()));
        assertThat(count("transfer")).isEqualTo(1);
        assertThat(balance(ASHA_USD)).isEqualByComparingTo("75.00");
        assertLedgerConsistent();
    }

    @Test
    void opposingTransfersDoNotDeadlock() throws Exception {
        // A->B and B->A at the same time. Without a consistent lock order this deadlocks.
        List<MockHttpServletResponse> responses = runConcurrently(20, i -> i % 2 == 0
                ? transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "1.00", "USD")
                : transfer(BEN, newKey(), BEN_USD, ASHA_USD, "1.00", "USD"));

        assertThat(responses).allSatisfy(r -> assertThat(r.getStatus()).isEqualTo(201));
        assertThat(balance(ASHA_USD).add(balance(BEN_USD))).isEqualByComparingTo("200.00");
        assertLedgerConsistent();
    }

    @Test
    void sameKeyRacingOnDifferentAccountsIsCaughtByTheUniqueConstraint() throws Exception {
        // The two requests lock different accounts, so the lock cannot serialise them.
        // The unique constraint (initiated_by, idempotency_key) is the last line of defence.
        String key = newKey();

        List<MockHttpServletResponse> responses = runConcurrently(2, i -> i == 0
                ? transfer(ASHA, key, ASHA_USD, BEN_USD, "10.00", "USD")
                : transfer(ASHA, key, ASHA_EUR, BEN_EUR, "10.00", "EUR"));

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 422);
        assertThat(count("transfer")).isEqualTo(1);
        assertThat(count("ledger_entry")).isEqualTo(2);
    }

    // ---------------------------------------------------------------- helpers

    private void assertLedgerConsistent() {
        assertThat(reconciliation.findBalanceMismatches()).isEmpty();
        assertThat(reconciliation.findUnbalancedTransfers()).isEmpty();
    }

    private MockHttpServletResponse transfer(UUID caller, String key, UUID source, UUID destination,
            String amount, String currency) {
        String body = """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"%s","currency":"%s"}
                """.formatted(source, destination, amount, currency);
        return mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", key)
                .header(HttpHeaders.AUTHORIZATION, bearerFor(caller))
                .content(body)
                .exchange()
                .getResponse();
    }

    private MockHttpServletResponse get(UUID caller, String path) {
        return mvc.get().uri(path)
                .header(HttpHeaders.AUTHORIZATION, bearerFor(caller))
                .exchange()
                .getResponse();
    }

    private String idOf(MockHttpServletResponse response) {
        try {
            return json.readTree(response.getContentAsString()).get("id").asString();
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String problemType(MockHttpServletResponse response) throws Exception {
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        return json.readTree(response.getContentAsString()).get("type").asString();
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private void insertAccount(UUID id, UUID owner, String number, String currency, String balance) {
        jdbc.update("""
                insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
                values (?, ?, ?, ?, 'ACTIVE', ?, ?)
                """, id, owner, number, currency, new BigDecimal(balance), new BigDecimal(balance));
    }

    private BigDecimal balance(UUID accountId) {
        return jdbc.queryForObject("select balance from account where id = ?", BigDecimal.class, accountId);
    }

    private BigDecimal ledgerNet(UUID transferId) {
        return jdbc.queryForObject("""
                select coalesce(sum(case direction when 'CREDIT' then amount else -amount end), 0)
                from ledger_entry where transfer_id = ?
                """, BigDecimal.class, transferId);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    @FunctionalInterface
    interface IndexedCall {
        MockHttpServletResponse call(int index) throws Exception;
    }

    /** Releases all requests at the same instant to maximise contention. */
    private static List<MockHttpServletResponse> runConcurrently(int requests, IndexedCall call) throws Exception {
        CountDownLatch startGate = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                int index = i;
                Callable<MockHttpServletResponse> task = () -> {
                    startGate.await();
                    return call.call(index);
                };
                futures.add(pool.submit(task));
            }
            startGate.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get());
            }
            return responses;
        }
    }
}
