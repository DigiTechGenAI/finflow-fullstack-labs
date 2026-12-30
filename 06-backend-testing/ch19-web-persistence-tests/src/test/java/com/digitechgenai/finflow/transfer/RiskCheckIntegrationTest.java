package com.digitechgenai.finflow.transfer;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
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
import com.digitechgenai.finflow.risk.client.RiskCheckStub;
import com.digitechgenai.finflow.risk.client.RiskCheckStub.Response;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The risk check, tracing and metrics through the whole application: real PostgreSQL, a real
 * HTTP risk-check stub, tracing and metrics switched on (Spring Boot leaves them off in tests
 * unless asked).
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@AutoConfigureMetrics
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class RiskCheckIntegrationTest {

    /** A W3C traceparent as a browser or gateway would send it: version-traceId-parentSpanId-flags. */
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    RiskCheckStub riskCheck;

    @Autowired
    MeterRegistry meters;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc); // Asha USD 100.00, Ben USD 100.00
        riskCheck.reset(); // another class may have used the shared stub just before this one
    }

    @AfterEach
    void resetStub() {
        riskCheck.reset(); // the stub is shared by every test class that uses this context
    }

    @Test
    void aDeclinedTransferIsRejectedAndWritesNothing() throws Exception {
        riskCheck.respondWith(Response.decline("velocity-rule-7"));

        MockHttpServletResponse response = transfer(newKey(), "25.00", null);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(body(response).get("type").asString()).isEqualTo("https://finflow.example/problems/transfer-declined");
        assertThat(response.getContentAsString()).doesNotContain("velocity-rule-7");
        assertNothingWritten();
    }

    @Test
    void anUnavailableRiskCheckReturns503AndTheSameKeySucceedsLater() throws Exception {
        riskCheck.respondWith(Response.status(503), Response.status(503)); // first attempt and its retry
        String key = newKey();

        MockHttpServletResponse failed = transfer(key, "25.00", null);

        assertThat(failed.getStatus()).isEqualTo(503);
        assertThat(failed.getHeader("Retry-After")).isEqualTo("5");
        assertThat(body(failed).get("type").asString())
                .isEqualTo("https://finflow.example/problems/risk-check-unavailable");
        assertThat(riskCheck.received()).hasSize(2);
        assertNothingWritten();

        MockHttpServletResponse retried = transfer(key, "25.00", null); // the stub approves again

        assertThat(retried.getStatus()).isEqualTo(201);
        assertThat(retried.getHeader("Idempotent-Replayed")).isEqualTo("false");
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("75.00");
    }

    @Test
    void aReplayDoesNotCallTheRiskCheckAgain() throws Exception {
        String key = newKey();
        assertThat(transfer(key, "25.00", null).getStatus()).isEqualTo(201);
        riskCheck.reset();

        MockHttpServletResponse replay = transfer(key, "25.00", null);

        assertThat(replay.getHeader("Idempotent-Replayed")).isEqualTo("true");
        assertThat(riskCheck.received()).isEmpty();
    }

    @Test
    void theTraceIdTravelsToTheRiskCheckAndBackInTheProblemDetails() throws Exception {
        riskCheck.respondWith(Response.decline("velocity-rule-7"));

        MockHttpServletResponse response = transfer(newKey(), "25.00", TRACEPARENT);

        // Same trace on the outgoing call, with a new parent span (FinFlow's client span).
        assertThat(riskCheck.received()).singleElement()
                .satisfies(received -> assertThat(received.traceparent())
                        .startsWith("00-" + TRACE_ID + "-")
                        .doesNotContain("00f067aa0ba902b7"));
        // ...and the support-facing correlation ID in the error body.
        assertThat(body(response).get("traceId").asString()).isEqualTo(TRACE_ID);
    }

    @Test
    void outcomesLockWaitsAndRiskCallsAreMeasured() throws Exception {
        long created = transfersWith("created");
        long declined = transfersWith("declined");
        long locks = timerCount(meters.find("finflow.account.lock").timer());
        long riskCalls = riskCheckCalls();

        assertThat(transfer(newKey(), "10.00", null).getStatus()).isEqualTo(201);
        riskCheck.respondWith(Response.decline("velocity-rule-7"));
        assertThat(transfer(newKey(), "10.00", null).getStatus()).isEqualTo(422);

        assertThat(transfersWith("created")).isEqualTo(created + 1);
        assertThat(transfersWith("declined")).isEqualTo(declined + 1);
        assertThat(timerCount(meters.find("finflow.account.lock").timer())).isEqualTo(locks + 1); // declined: no lock
        assertThat(riskCheckCalls()).isEqualTo(riskCalls + 2);
    }

    @Test
    void probesReportUp() {
        assertThat(mvc.get().uri("/actuator/health/liveness")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    // ---------------------------------------------------------------- helpers

    private MockHttpServletResponse transfer(String key, String amount, String traceparent) {
        String body = """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"%s","currency":"USD"}
                """.formatted(ASHA_USD, BEN_USD, amount);
        var request = mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", key)
                .header(HttpHeaders.AUTHORIZATION, bearerFor(ASHA))
                .content(body);
        if (traceparent != null) {
            request = request.header("traceparent", traceparent);
        }
        return request.exchange().getResponse();
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsString());
    }

    private void assertNothingWritten() {
        assertThat(count(jdbc, "transfer")).isZero();
        assertThat(count(jdbc, "ledger_entry")).isZero();
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
    }

    private long transfersWith(String outcome) {
        return timerCount(meters.find("finflow.transfers").tag("outcome", outcome).timer());
    }

    /** One timer per tag combination (status, outcome, ...): add them all up. */
    private long riskCheckCalls() {
        return meters.find("http.client.requests").tag("uri", "/v1/assessments").timers().stream()
                .mapToLong(Timer::count).sum();
    }

    private static long timerCount(Timer timer) {
        return timer == null ? 0 : timer.count();
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
