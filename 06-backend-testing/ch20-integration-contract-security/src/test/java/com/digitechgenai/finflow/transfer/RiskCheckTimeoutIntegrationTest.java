package com.digitechgenai.finflow.transfer;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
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
import com.digitechgenai.finflow.risk.client.WireMockRiskCheck;
import com.digitechgenai.finflow.risk.client.WireMockRiskCheckConfig;

/**
 * Scenario 5 (API timeout and retry handling) against the risk-check simulator that ships with
 * compose.yaml. The read timeout in the test profile is 2 s; the client retries once after 100 ms.
 * The shipped mappings are driven by the transfer reference: simulate-slow (3 s), simulate-outage
 * (503), simulate-decline; the other cases add a stub for one test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureMetrics
@Import({ PostgresTestcontainersConfig.class, WireMockRiskCheckConfig.class })
@ActiveProfiles("test")
class RiskCheckTimeoutIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WireMockRiskCheck riskCheck;

    @Autowired
    MeterRegistry meters;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc); // Asha USD 100.00, Ben USD 100.00
    }

    @AfterEach
    void resetSimulator() {
        riskCheck.reset();
    }

    @Test
    void anOrdinaryReferenceIsApprovedByTheShippedMappings() {
        assertThat(transfer(newKey(), "rent").getStatus()).isEqualTo(201);

        assertThat(riskCheck.assessmentCalls()).isEqualTo(1);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("75.00");
    }

    @Test
    void aSlowRiskCheckTimesOutIsRetriedOnceAndFailsClosedWith503() {
        double retriesBefore = retries();
        long started = System.nanoTime();

        MockHttpServletResponse response = transfer(newKey(), "simulate-slow");

        Duration took = Duration.ofNanos(System.nanoTime() - started);
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("5");
        assertThat(riskCheck.assessmentCalls()).isEqualTo(2);
        assertThat(retries()).isEqualTo(retriesBefore + 1);
        // Two read timeouts of 2 s plus the 100 ms pause: the caller's worst case is bounded and known.
        assertThat(took).isBetween(Duration.ofMillis(4_000), Duration.ofMillis(6_000));
        assertNothingWritten();
    }

    @Test
    void anOutageIsRetriedOnceThenTheSameKeySucceedsWhenTheServiceIsBack() {
        String key = newKey();

        MockHttpServletResponse failed = transfer(key, "simulate-outage");

        assertThat(failed.getStatus()).isEqualTo(503);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(2);
        assertNothingWritten();

        // The outage is driven by the reference, so the "service is back" for a new reference
        // only. The same key with a different body would be a 422; prove recovery on a new key.
        assertThat(transfer(newKey(), "rent").getStatus()).isEqualTo(201);
    }

    @Test
    void aSlowFirstAnswerAndAFastSecondAnswerStillMovesTheMoneyOnce() {
        riskCheck.stub(scenarioStep("Started", "answered-slowly", 3_000));
        riskCheck.stub(scenarioStep("answered-slowly", "answered-slowly", 0));
        double retriesBefore = retries();

        MockHttpServletResponse response = transfer(newKey(), "flaky");

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(2);
        assertThat(retries()).isEqualTo(retriesBefore + 1);
        assertThat(count(jdbc, "transfer")).isEqualTo(1);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("75.00");
    }

    @Test
    void anEmptyResponseIsTreatedAsAnOutage() {
        riskCheck.stub(fault("EMPTY_RESPONSE"));

        MockHttpServletResponse response = transfer(newKey(), "rent");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(2);
        assertNothingWritten();
    }

    @Test
    void garbageOnTheWireIsTreatedAsAnOutage() {
        riskCheck.stub(fault("RANDOM_DATA_THEN_CLOSE"));

        MockHttpServletResponse response = transfer(newKey(), "rent");

        assertThat(response.getStatus()).isEqualTo(503);
        assertNothingWritten();
    }

    @Test
    void anOkWithAnEmptyBodyIsNotAnApproval() {
        // Chapter 20, found by the coverage report: 200 with no body at all. Not retried either:
        // the client treats it as a broken answer, not a transient failure.
        riskCheck.stub("""
                {"priority":0,"request":{"method":"POST","url":"/v1/assessments"},"response":{"status":200}}
                """);

        MockHttpServletResponse response = transfer(newKey(), "rent");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(1);
        assertNothingWritten();
    }

    @Test
    void anAnswerWeDoNotUnderstandIsNotRetriedAndIsNotAnApproval() {
        riskCheck.stub(answer(200, """
                {"decision":"REVIEW"}"""));

        MockHttpServletResponse response = transfer(newKey(), "rent");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(1); // asking again would get the same answer
        assertNothingWritten();
    }

    @Test
    void aClientErrorFromTheServiceIsNotRetried() {
        riskCheck.stub(answer(400, """
                {"error":"bad request"}"""));

        MockHttpServletResponse response = transfer(newKey(), "rent");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(1);
        assertNothingWritten();
    }

    @Test
    void aDeclineFromTheShippedMappingsIs422AndIsNotRetried() {
        MockHttpServletResponse response = transfer(newKey(), "simulate-decline");

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(riskCheck.assessmentCalls()).isEqualTo(1);
        assertNothingWritten();
    }

    // ---------------------------------------------------------------- stubs (priority 0 beats the shipped files)

    private static String scenarioStep(String requiredState, String newState, int delayMillis) {
        return """
                {"priority":0,
                 "scenarioName":"slow-then-fast","requiredScenarioState":"%s","newScenarioState":"%s",
                 "request":{"method":"POST","url":"/v1/assessments"},
                 "response":{"status":200,"fixedDelayMilliseconds":%d,
                             "headers":{"Content-Type":"application/json"},"jsonBody":{"decision":"APPROVE"}}}
                """.formatted(requiredState, newState, delayMillis);
    }

    private static String fault(String fault) {
        return """
                {"priority":0,"request":{"method":"POST","url":"/v1/assessments"},"response":{"fault":"%s"}}
                """.formatted(fault);
    }

    private static String answer(int status, String body) {
        return """
                {"priority":0,"request":{"method":"POST","url":"/v1/assessments"},
                 "response":{"status":%d,"headers":{"Content-Type":"application/json"},"body":%s}}
                """.formatted(status, quoted(body));
    }

    private static String quoted(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    // ---------------------------------------------------------------- helpers

    private MockHttpServletResponse transfer(String key, String reference) {
        String body = """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"25.00","currency":"USD","reference":"%s"}
                """.formatted(ASHA_USD, BEN_USD, reference);
        return mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", key)
                .header(HttpHeaders.AUTHORIZATION, bearerFor(ASHA))
                .content(body)
                .exchange().getResponse();
    }

    private double retries() {
        Counter counter = meters.find("finflow.risk.check.retries").counter();
        return counter == null ? 0 : counter.count();
    }

    private void assertNothingWritten() {
        assertThat(count(jdbc, "transfer")).isZero();
        assertThat(count(jdbc, "ledger_entry")).isZero();
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
