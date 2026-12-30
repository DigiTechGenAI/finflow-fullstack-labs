package com.digitechgenai.finflow.transfer;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_EUR;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.ledger.application.LedgerReconciliation;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.shared.concurrency.Race;

import tools.jackson.databind.json.JsonMapper;

/**
 * Scenarios 1, 2 and 6 under real contention, through the whole HTTP pipeline (moved here from
 * TransferApiIntegrationTest in Chapter 20). Each race runs once per build; the repeated CI job
 * runs every race many times (-Dfinflow.concurrency.rounds=25), because one green run of a race
 * proves little. After every round the Chapter 12 reconciliation queries must find nothing.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
@Tag("concurrency")
class TransferConcurrencyIntegrationTest {

    private static final String ROUNDS = "com.digitechgenai.finflow.shared.concurrency.Race#rounds";
    private static final UUID BEN_EUR = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000002");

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
        FinflowTestData.reset(jdbc); // Asha USD 100.00 and EUR 50.00, Ben USD 100.00
        FinflowTestData.insertAccount(jdbc, BEN_EUR, BEN, "FF00BENC0002", "EUR", "0.00", "ACTIVE");
    }

    @ParameterizedTest(name = "round {0}")
    @MethodSource(ROUNDS)
    void concurrentTransfersNeverOverspend(int round) throws Exception {
        // 20 parallel requests of 10.00 against a balance of 100.00: exactly 10 may succeed.
        List<MockHttpServletResponse> responses = Race.run(20,
                i -> transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "10.00", "USD"));

        assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(10);
        assertThat(responses).filteredOn(r -> r.getStatus() == 422).hasSize(10);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("0.00");
        assertThat(balanceOf(jdbc, BEN_USD)).isEqualByComparingTo("200.00");
        assertThat(count(jdbc, "ledger_entry")).isEqualTo(20);
        assertLedgerConsistent();
    }

    @ParameterizedTest(name = "round {0}")
    @MethodSource(ROUNDS)
    void concurrentDuplicatesWithTheSameKeyCreateExactlyOneTransfer(int round) throws Exception {
        String key = newKey();

        List<MockHttpServletResponse> responses = Race.run(10,
                i -> transfer(ASHA, key, ASHA_USD, BEN_USD, "25.00", "USD"));

        assertThat(responses).allSatisfy(r -> assertThat(r.getStatus()).isEqualTo(201));
        assertThat(responses).filteredOn(r -> "false".equals(r.getHeader("Idempotent-Replayed"))).hasSize(1);
        assertThat(responses).extracting(this::idOf).containsOnly(idOf(responses.getFirst()));
        assertThat(count(jdbc, "transfer")).isEqualTo(1);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("75.00");
        assertLedgerConsistent();
    }

    @ParameterizedTest(name = "round {0}")
    @MethodSource(ROUNDS)
    void opposingTransfersDoNotDeadlock(int round) throws Exception {
        // A->B and B->A at the same time. Without a consistent lock order this deadlocks.
        List<MockHttpServletResponse> responses = Race.run(20, i -> i % 2 == 0
                ? transfer(ASHA, newKey(), ASHA_USD, BEN_USD, "1.00", "USD")
                : transfer(BEN, newKey(), BEN_USD, ASHA_USD, "1.00", "USD"));

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(201);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
        assertThat(balanceOf(jdbc, BEN_USD)).isEqualByComparingTo("100.00");
        assertLedgerConsistent();
    }

    @ParameterizedTest(name = "round {0}")
    @MethodSource(ROUNDS)
    void sameKeyRacingOnDifferentAccountsIsCaughtByTheUniqueConstraint(int round) throws Exception {
        // The two requests lock different accounts, so the lock cannot serialise them.
        // The unique constraint (initiated_by, idempotency_key) is the last line of defence.
        String key = newKey();

        List<MockHttpServletResponse> responses = Race.run(2, i -> i == 0
                ? transfer(ASHA, key, ASHA_USD, BEN_USD, "10.00", "USD")
                : transfer(ASHA, key, ASHA_EUR, BEN_EUR, "10.00", "EUR"));

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 422);
        assertThat(count(jdbc, "transfer")).isEqualTo(1);
        assertThat(count(jdbc, "ledger_entry")).isEqualTo(2);
        assertLedgerConsistent();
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

    private String idOf(MockHttpServletResponse response) {
        try {
            return json.readTree(response.getContentAsString()).get("id").asString();
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
