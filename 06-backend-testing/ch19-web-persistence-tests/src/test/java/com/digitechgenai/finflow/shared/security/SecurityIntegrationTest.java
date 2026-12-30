package com.digitechgenai.finflow.shared.security;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.NORA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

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
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Authentication end to end: real token validation (signature, issuer, audience, expiry), the
 * Keycloak role mapping, URL rules, and the link from token subject to FinFlow customer.
 * Tokens are signed by TestTokens and checked by the same decoder that checks Keycloak's.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@AutoConfigureMetrics
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class SecurityIntegrationTest {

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
        riskCheck.reset();
    }

    // ------------------------------------------------------------------ authentication (401)

    @Test
    void noTokenIs401WithProblemDetailsAndTraceId() throws Exception {
        MockHttpServletResponse response = transfer(null);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
        JsonNode body = body(response);
        assertThat(body.get("type").asString()).isEqualTo(PROBLEMS + "authentication-required");
        assertThat(body.get("instance").asString()).isEqualTo("/api/v1/transfers");
        assertThat(body.get("traceId").asString()).hasSize(32);
        assertNothingWritten();
    }

    @Test
    void theChapter13DemoHeaderNoLongerIdentifiesAnyone() {
        MockHttpServletResponse response = mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("X-Demo-Customer-Id", FinflowTestData.ASHA.toString())
                .content(transferBody())
                .exchange().getResponse();

        assertThat(response.getStatus()).isEqualTo(401);
        assertNothingWritten();
    }

    @Test
    void anExpiredTokenIsRejected() throws Exception {
        // Spring Security allows 60 seconds of clock skew, so "expired" here means well past it.
        String token = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER")
                .expiresAt(Instant.now().minus(Duration.ofMinutes(5))).compact();

        MockHttpServletResponse response = transfer(token);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("error=\"invalid_token\"");
        // The reason is in the header, for client code; the body, for people, stays generic.
        assertThat(body(response).get("detail").asString()).isEqualTo("A valid access token is required.");
        assertNothingWritten();
    }

    @Test
    void aTokenMeantForAnotherApplicationIsRejected() {
        String token = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").audience("partner-portal").compact();

        assertThat(transfer(token).getStatus()).isEqualTo(401);
        assertNothingWritten();
    }

    @Test
    void aTokenFromAnotherIssuerIsRejected() {
        String token = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER")
                .issuer("https://idp.attacker.test/realms/finflow").compact();

        assertThat(transfer(token).getStatus()).isEqualTo(401);
        assertNothingWritten();
    }

    @Test
    void aTokenSignedWithAnUntrustedKeyIsRejected() {
        String token = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").signedByStranger().compact();

        assertThat(transfer(token).getStatus()).isEqualTo(401);
        assertNothingWritten();
    }

    @Test
    void anUnsignedTokenIsRejected() {
        String token = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").unsigned().compact();

        assertThat(token).endsWith(".");          // header.payload. with an empty signature
        assertThat(transfer(token).getStatus()).isEqualTo(401);
        assertNothingWritten();
    }

    // ------------------------------------------------------------------- authorisation (403)

    @Test
    void aTellerCannotCreateTransfers() throws Exception {
        MockHttpServletResponse response = transfer(TestTokens.token().subject("tina").roles("TELLER").compact());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("error=\"insufficient_scope\"");
        assertThat(body(response).get("type").asString()).isEqualTo(PROBLEMS + "access-denied");
        assertThat(body(response).get("traceId").asString()).hasSize(32);
        assertNothingWritten();
    }

    @Test
    void rolesOutsideRealmAccessAreNotMapped() {
        // Same role, wrong place in the token: the expression finds nothing, so no ROLE_CUSTOMER.
        String token = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").rolesAtTopLevel().compact();

        assertThat(transfer(token).getStatus()).isEqualTo(403);
        assertNothingWritten();
    }

    @Test
    void aCustomerWithoutAFinFlowProfileIsForbidden() throws Exception {
        MockHttpServletResponse response = transfer(TestTokens.token().subject(NORA_SUBJECT).roles("CUSTOMER").compact());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response).get("type").asString()).isEqualTo(PROBLEMS + "customer-profile-missing");
        assertThat(riskCheck.received()).isEmpty();
        assertNothingWritten();
    }

    @Test
    void endpointsWithoutARuleAreDenied() {
        MockHttpServletResponse response = mvc.get().uri("/api/v1/not-yet-secured")
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER", "ADMIN"))
                .exchange().getResponse();

        assertThat(response.getStatus()).isEqualTo(403);
    }

    // --------------------------------------------------------------------------- success

    @Test
    void aValidCustomerTokenCreatesATransferWithoutASession() {
        MockHttpServletResponse response = transfer(TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").compact());

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();     // stateless: no JSESSIONID
        assertThat(count(jdbc, "transfer")).isEqualTo(1);
    }

    @Test
    void protectedResourceMetadataNamesOurIssuer() throws Exception {
        MockHttpServletResponse response = mvc.get().uri("/.well-known/oauth-protected-resource").exchange().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode metadata = body(response);
        assertThat(metadata.get("authorization_servers").get(0).asString()).isEqualTo(TestTokens.ISSUER);
        assertThat(metadata.get("bearer_methods_supported").get(0).asString()).isEqualTo("header");
        assertThat(metadata.get("tls_client_certificate_bound_access_tokens").asBoolean()).isFalse();
    }

    // -------------------------------------------------------------------------- actuator

    @Test
    void probesAreOpenButOtherActuatorEndpointsNeedAnAdmin() {
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatusOk();
        assertThat(mvc.get().uri("/actuator/metrics")).hasStatus(401);
        assertThat(mvc.get().uri("/actuator/metrics")
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"))).hasStatus(403);
        assertThat(mvc.get().uri("/actuator/metrics")
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer("adam", "ADMIN"))).hasStatusOk();
    }

    // --------------------------------------------------------------------------- helpers

    private MockHttpServletResponse transfer(String token) {
        var request = mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(transferBody());
        if (token != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return request.exchange().getResponse();
    }

    private static String transferBody() {
        return """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"10.00","currency":"USD"}
                """.formatted(ASHA_USD, BEN_USD);
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsString());
    }

    private void assertNothingWritten() {
        assertThat(count(jdbc, "transfer")).isZero();
        assertThat(count(jdbc, "ledger_entry")).isZero();
    }
}
