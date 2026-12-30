package com.digitechgenai.finflow.shared.security;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_SUBJECT;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.nimbusds.jose.JWSAlgorithm;

/**
 * Chapter 17: what a browser sees. CORS for the Angular app, the security headers on every
 * response, and the token rules that are not about who the caller is: which signature algorithm,
 * how much clock skew, and what happens when the identity provider rotates its keys.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class BrowserSecurityIntegrationTest {

    private static final String APP = "http://localhost:4200";      // finflow.cors.allowed-origins in the test profile
    private static final String STRANGER = "https://evil.example";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
    }

    // ------------------------------------------------------------------ CORS

    @Test
    void theAngularAppMayAskToPostATransfer() {
        MockHttpServletResponse preflight = preflight(APP, "POST", "authorization,content-type,idempotency-key");

        assertThat(preflight.getStatus()).isEqualTo(200);
        assertThat(preflight.getHeader("Access-Control-Allow-Origin")).isEqualTo(APP);
        assertThat(preflight.getHeader("Access-Control-Allow-Methods")).contains("POST");
        assertThat(preflight.getHeader("Access-Control-Allow-Headers").toLowerCase())
                .contains("authorization", "content-type", "idempotency-key");
        assertThat(preflight.getHeader("Access-Control-Max-Age")).isEqualTo("3600");
        // Bearer tokens, not cookies: the browser is never told it may send credentials.
        assertThat(preflight.getHeader("Access-Control-Allow-Credentials")).isNull();
    }

    @Test
    void anotherOriginIsRefusedAtThePreflight() {
        MockHttpServletResponse preflight = preflight(STRANGER, "POST", "authorization,content-type");

        assertThat(preflight.getStatus()).isEqualTo(403);
        assertThat(preflight.getHeader("Access-Control-Allow-Origin")).isNull();
    }

    @Test
    void aMethodNotOnTheListIsRefused() {
        assertThat(preflight(APP, "DELETE", "authorization").getStatus()).isEqualTo(403);
        assertThat(preflight(APP, "PUT", "authorization").getStatus()).isEqualTo(403);
    }

    @Test
    void aHeaderNotOnTheListIsLeftOutAndTheBrowserRefuses() {
        // Observed with Spring Framework 7.1: the preflight succeeds, but the answer lists only the allowed
        // headers. The browser compares that list with what the page asked for and blocks the request itself.
        MockHttpServletResponse preflight = preflight(APP, "GET", "authorization,x-debug-user");

        assertThat(preflight.getStatus()).isEqualTo(200);
        assertThat(preflight.getHeader("Access-Control-Allow-Headers")).isEqualToIgnoringCase("authorization");
    }

    @Test
    void theAppCanReadTheHeadersItNeeds() {
        MockHttpServletResponse response = mvc.get().uri("/api/v1/accounts")
                .header(HttpHeaders.ORIGIN, APP)
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"))
                .exchange().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo(APP);
        assertThat(response.getHeader("Access-Control-Expose-Headers"))
                .contains("Location", "Retry-After", "Idempotent-Replayed", "WWW-Authenticate");
        assertThat(response.getHeaders(HttpHeaders.VARY)).contains("Origin");
    }

    @Test
    void aRefusalIsReadableByTheAppToo() {
        // Without CORS headers on the 401, the app's JavaScript would see only "network error".
        MockHttpServletResponse response = mvc.get().uri("/api/v1/accounts")
                .header(HttpHeaders.ORIGIN, APP)
                .exchange().getResponse();

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo(APP);
    }

    @Test
    void corsIsNotAuthentication() {
        String asha = TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER");

        // A browser page from another origin: refused before the controller runs.
        assertThat(mvc.get().uri("/api/v1/accounts").header(HttpHeaders.ORIGIN, STRANGER)
                .header(HttpHeaders.AUTHORIZATION, asha).exchange().getResponse().getStatus()).isEqualTo(403);
        // curl, a script, a server: no Origin header, so CORS does not apply. The token is what protects the API.
        assertThat(mvc.get().uri("/api/v1/accounts")
                .header(HttpHeaders.AUTHORIZATION, asha).exchange().getResponse().getStatus()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ security headers

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "200", "401", "403", "404" })
    void everyResponseCarriesTheApiSecurityHeaders(String expectedStatus) {
        MockHttpServletResponse response = switch (expectedStatus) {
            case "200" -> get("/api/v1/accounts", TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"));
            case "401" -> get("/api/v1/accounts", null);
            case "403" -> get("/api/v1/admin/audit-events", TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"));
            default -> get("/api/v1/accounts/99999999-9999-4999-8999-999999999999",
                    TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"));
        };

        assertThat(response.getStatus()).isEqualTo(Integer.parseInt(expectedStatus));
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("default-src 'none'; frame-ancestors 'none'");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(response.getHeader("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
        // Plain HTTP: HSTS would be meaningless here, and Spring Security does not send it.
        assertThat(response.getHeader("Strict-Transport-Security")).isNull();
    }

    @Test
    void hstsIsSentOverHttps() {
        MockHttpServletResponse response = mvc.get().uri("/api/v1/accounts").secure(true)
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"))
                .exchange().getResponse();

        assertThat(response.getHeader("Strict-Transport-Security")).isEqualTo("max-age=31536000 ; includeSubDomains");
    }

    // ------------------------------------------------------------------ token rules

    @Test
    void onlyRs256IsAcceptedEvenWithTheRightKey() {
        String rs512 = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").algorithm(JWSAlgorithm.RS512).compact();
        String confused = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").hmacWithPublicKey().compact();

        assertThat(get("/api/v1/accounts", "Bearer " + rs512).getStatus()).isEqualTo(401);
        assertThat(get("/api/v1/accounts", "Bearer " + confused).getStatus()).isEqualTo(401);
    }

    @Test
    void sixtySecondsOfClockSkewAreTolerated() {
        String expired30sAgo = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER")
                .expiresAt(Instant.now().minus(Duration.ofSeconds(30))).compact();
        String expired2minAgo = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER")
                .expiresAt(Instant.now().minus(Duration.ofMinutes(2))).compact();

        assertThat(get("/api/v1/accounts", "Bearer " + expired30sAgo).getStatus()).isEqualTo(200);
        assertThat(get("/api/v1/accounts", "Bearer " + expired2minAgo).getStatus()).isEqualTo(401);
    }

    @Test
    void aNewSigningKeyIsPickedUpWithoutARestart() {
        // The application has already fetched and cached the key set, which has only "test-key".
        assertThat(get("/api/v1/accounts", TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER")).getStatus()).isEqualTo(200);

        TestTokens.rotateKeys();
        String signedWithNewKey = TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER").signedByNextKey().compact();

        assertThat(get("/api/v1/accounts", "Bearer " + signedWithNewKey).getStatus()).isEqualTo(200);
        // The old key is still published, so tokens already issued keep working.
        assertThat(get("/api/v1/accounts", TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER")).getStatus()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ helpers

    private MockHttpServletResponse preflight(String origin, String method, String headers) {
        return mvc.options().uri("/api/v1/transfers")
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, headers)
                .exchange().getResponse();
    }

    private MockHttpServletResponse get(String path, String authorization) {
        var request = mvc.get().uri(path);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return request.exchange().getResponse();
    }
}
