package com.digitechgenai.finflow.shared.security;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.Base64;
import java.time.Duration;
import java.util.UUID;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The real identity provider: Keycloak with the committed realm, real logins (Authorization Code
 * with PKCE), real signing keys fetched from Keycloak's JWK Set. Proves that the configuration in
 * application.yaml (issuer, audience, role expression) matches the tokens Keycloak actually issues.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class KeycloakIntegrationTest {

    private static final String WEB_CLIENT_CALLBACK = "http://localhost:4200/callback";

    @Container
    static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.2")
            .withCommand("start-dev", "--import-realm")
            .withEnv("KC_HEALTH_ENABLED", "true")
            .withCopyFileToContainer(MountableFile.forHostPath("keycloak/finflow-realm.json"),
                    "/opt/keycloak/data/import/finflow-realm.json")
            .withExposedPorts(8080, 9000)
            .waitingFor(Wait.forHttp("/health/ready").forPort(9000))
            .withStartupTimeout(Duration.ofMinutes(4));

    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KeycloakIntegrationTest::realm);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> realm() + "/protocol/openid-connect/certs");
    }

    static String realm() {
        return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080) + "/realms/finflow";
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
    }

    @Test
    void ashaSignsInWithTheWebClientAndMovesMoney() {
        String token = login("finflow-web", WEB_CLIENT_CALLBACK, "asha", "asha-demo-only");

        MockHttpServletResponse response = transfer(token);

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("90.00");
    }

    @Test
    void ashasTokenForAnotherApplicationIsRejected() {
        // Same user, same Keycloak, same CUSTOMER role, valid signature: but no "finflow-api" audience.
        String token = login("partner-portal", "http://localhost:4300/callback", "asha", "asha-demo-only");

        assertThat(transfer(token).getStatus()).isEqualTo(401);
        assertThat(count(jdbc, "transfer")).isZero();
    }

    @Test
    void aTellerIsAuthenticatedButNotAllowedToTransfer() {
        String token = login("finflow-web", WEB_CLIENT_CALLBACK, "tina", "tina-demo-only");

        assertThat(transfer(token).getStatus()).isEqualTo(403);
        assertThat(mvc.get().uri("/api/v1/transfer-policy")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).hasStatusOk();
    }

    @Test
    void aTellersBranchComesFromHerKeycloakGroup() throws Exception {
        String token = login("finflow-web", WEB_CLIENT_CALLBACK, "tina", "tina-demo-only");

        JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertThat(claims.get("groups").get(0).asString()).isEqualTo("/branches/BR-EAST");
        assertThat(get(token, "/api/v1/accounts/" + ASHA_USD).getStatus()).isEqualTo(200);
        assertThat(get(token, "/api/v1/accounts/" + BEN_USD).getStatus()).isEqualTo(404);
    }

    @Test
    void anAdminFromKeycloakCanFreezeButNotRead() {
        String token = login("finflow-web", WEB_CLIENT_CALLBACK, "adam", "adam-demo-only");

        assertThat(mvc.post().uri("/api/v1/admin/accounts/{id}/freeze", BEN_USD)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reasonCode\":\"SUSPECTED_FRAUD\",\"caseReference\":\"CASE-1\"}")).hasStatusOk();
        assertThat(get(token, "/api/v1/accounts/" + BEN_USD).getStatus()).isEqualTo(403);
    }

    @Test
    void aKeycloakCustomerWithoutAFinFlowProfileIsForbidden() throws Exception {
        String token = login("finflow-web", WEB_CLIENT_CALLBACK, "nora", "nora-demo-only");

        MockHttpServletResponse response = transfer(token);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json.readTree(response.getContentAsString()).get("type").asString())
                .endsWith("/customer-profile-missing");
    }

    private MockHttpServletResponse get(String token, String path) {
        return mvc.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange().getResponse();
    }

    private static String login(String clientId, String redirectUri, String username, String password) {
        return KeycloakLogin.accessToken(URI.create(realm()), clientId, redirectUri, username, password);
    }

    private MockHttpServletResponse transfer(String token) {
        return mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .content("""
                        {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"10.00","currency":"USD"}
                        """.formatted(ASHA_USD, BEN_USD))
                .exchange().getResponse();
    }
}
