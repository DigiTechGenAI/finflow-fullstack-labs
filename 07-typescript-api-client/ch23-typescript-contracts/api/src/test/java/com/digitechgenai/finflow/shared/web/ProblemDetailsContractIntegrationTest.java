package com.digitechgenai.finflow.shared.web;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.TINA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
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
import com.digitechgenai.finflow.shared.security.TestTokens;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The error contract every FinFlow client codes against (RFC 9457 Problem Details): whatever goes
 * wrong, and whichever layer notices it (Spring MVC, Spring Security, method security, our own
 * services, a downstream outage), the body has the same shape. One row per way of failing.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class ProblemDetailsContractIntegrationTest {

    private static final String PROBLEMS = "https://finflow.example/problems/";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    RiskCheckStub riskCheck;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
    }

    @AfterEach
    void resetStub() {
        riskCheck.reset();
    }

    record Case(String name, int status, String type, String instance,
            Function<ProblemDetailsContractIntegrationTest, MockHttpServletResponse> call) {

        @Override
        public String toString() {
            return status + " " + name;
        }
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                new Case("invalid body (Bean Validation)", 400, "validation-error", "/api/v1/transfers",
                        t -> t.transfer(bearerFor(ASHA), MediaType.APPLICATION_JSON, "abc")),
                new Case("unparseable path variable", 400, "validation-error", "/api/v1/accounts/not-a-uuid",
                        t -> t.get("/api/v1/accounts/not-a-uuid", bearerFor(ASHA))),
                new Case("no token (Spring Security filter)", 401, "authentication-required", "/api/v1/accounts",
                        t -> t.get("/api/v1/accounts", null)),
                new Case("teller creating a transfer (URL rule)", 403, null, "/api/v1/transfers",
                        t -> t.transfer(TestTokens.bearer(TINA_SUBJECT, "TELLER"), MediaType.APPLICATION_JSON,
                                "25.00")),
                new Case("someone else's account (method security, hidden as 404)", 404, null,
                        "/api/v1/accounts/" + BEN_USD,
                        t -> t.get("/api/v1/accounts/" + BEN_USD, bearerFor(ASHA))),
                new Case("wrong content type (Spring MVC)", 415, "unsupported-media-type", "/api/v1/transfers",
                        t -> t.transfer(bearerFor(ASHA), MediaType.TEXT_PLAIN, "25.00")),
                new Case("insufficient funds (business rule)", 422, null, "/api/v1/transfers",
                        t -> t.transfer(bearerFor(ASHA), MediaType.APPLICATION_JSON, "1000.00")),
                new Case("risk check down (downstream outage)", 503, "risk-check-unavailable", "/api/v1/transfers",
                        t -> {
                            t.riskCheck.respondWith(Response.status(503), Response.status(503));
                            return t.transfer(bearerFor(ASHA), MediaType.APPLICATION_JSON, "25.00");
                        }))
                .map(Arguments::of);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failures")
    void everyFailureHasTheSameProblemDetailsShape(Case failure) throws Exception {
        MockHttpServletResponse response = failure.call().apply(this);

        assertThat(response.getStatus()).isEqualTo(failure.status());
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        JsonNode body = json.readTree(response.getContentAsString());
        assertThat(body.get("status").asInt()).as("status in the body equals the HTTP status")
                .isEqualTo(failure.status());
        assertThat(body.get("type").asString()).as("type").startsWith(PROBLEMS);
        if (failure.type() != null) {
            assertThat(body.get("type").asString()).isEqualTo(PROBLEMS + failure.type());
        }
        assertThat(body.get("title").asString()).as("title").isNotBlank();
        assertThat(body.get("instance").asString()).as("instance").isEqualTo(failure.instance());
        assertThat(body.get("traceId").asString()).as("traceId").matches("[0-9a-f]{32}");
        assertThat(response.getContentAsString()).as("no stack traces or exception names leak")
                .doesNotContain("Exception", "at com.", "org.springframework");
    }

    // ---------------------------------------------------------------- helpers

    MockHttpServletResponse transfer(String bearer, MediaType contentType, String amount) {
        String body = """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"%s","currency":"USD"}
                """.formatted(ASHA_USD, BEN_USD, amount);
        var request = mvc.post().uri("/api/v1/transfers")
                .contentType(contentType)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body);
        if (bearer != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, bearer);
        }
        return request.exchange().getResponse();
    }

    MockHttpServletResponse get(String path, String bearer) {
        var request = mvc.get().uri(path);
        if (bearer != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, bearer);
        }
        return request.exchange().getResponse();
    }
}
