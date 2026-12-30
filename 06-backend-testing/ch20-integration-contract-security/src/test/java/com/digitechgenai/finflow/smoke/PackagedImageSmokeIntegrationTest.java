package com.digitechgenai.finflow.smoke;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.risk.client.WireMockRiskCheck;
import com.digitechgenai.finflow.shared.security.KeycloakLogin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The last check before a release: the image built from the Dockerfile, started with the prod
 * profile next to PostgreSQL, the risk-check simulator and Keycloak, and called over real HTTP
 * with tokens from a real Keycloak login. Nothing is mocked and no Spring test support is used:
 * the test sees the application exactly as a client does. Run with ./mvnw -Psmoke verify
 * (the jar must be packaged first; verify does that).
 */
@Tag("smoke")
class PackagedImageSmokeIntegrationTest {

    private static final String WEB_CLIENT_CALLBACK = "http://localhost:4200/callback";

    private static final Network NETWORK = Network.newNetwork();

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(PostgresTestcontainersConfig.POSTGRES_IMAGE)
            .withNetwork(NETWORK).withNetworkAliases("postgres");

    private static final WireMockRiskCheck RISK_CHECK = new WireMockRiskCheck()
            .withNetwork(NETWORK).withNetworkAliases("risk-check-sim");

    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.2")
            .withNetwork(NETWORK).withNetworkAliases("keycloak")
            .withCommand("start-dev", "--import-realm")
            .withEnv("KC_HEALTH_ENABLED", "true")
            .withCopyFileToContainer(MountableFile.forHostPath("keycloak/finflow-realm.json"),
                    "/opt/keycloak/data/import/finflow-realm.json")
            .withExposedPorts(8080, 9000)
            .waitingFor(Wait.forHttp("/health/ready").forPort(9000))
            .withStartupTimeout(Duration.ofMinutes(4));

    private static GenericContainer<?> api;
    private static JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeAll
    static void startTheStack() {
        Startables.deepStart(POSTGRES, RISK_CHECK, KEYCLOAK).join();

        api = new GenericContainer<>(new ImageFromDockerfile("finflow-api-smoke", true)
                .withDockerfile(Path.of("Dockerfile").toAbsolutePath())) // the parent folder is the build context
                .withNetwork(NETWORK)
                .withEnv("SPRING_PROFILES_ACTIVE", "prod")
                .withEnv("FINFLOW_DB_URL", "jdbc:postgresql://postgres:5432/" + POSTGRES.getDatabaseName())
                .withEnv("FINFLOW_DB_USER", POSTGRES.getUsername())
                .withEnv("FINFLOW_DB_PASSWORD", POSTGRES.getPassword())
                .withEnv("FINFLOW_RISKCHECK_BASEURL", "http://risk-check-sim:8080")
                .withEnv("FINFLOW_RISKCHECK_APIKEY", "smoke-test-only")
                // Tokens carry the issuer the test's login used (the host's view of Keycloak);
                // the API fetches the keys over the container network, as in compose.yaml.
                .withEnv("FINFLOW_OIDC_ISSUER_URI", realm())
                .withEnv("FINFLOW_OIDC_JWK_SET_URI", "http://keycloak:8080/realms/finflow/protocol/openid-connect/certs")
                // No collector in this test: keep the prod profile, switch off the export only.
                .withEnv("MANAGEMENT_TRACING_EXPORT_OTLP_ENABLED", "false")
                .withEnv("MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED", "false")
                .withExposedPorts(8080, 8081)
                .waitingFor(Wait.forHttp("/actuator/health/readiness").forPort(8081))
                .withStartupTimeout(Duration.ofMinutes(3));
        api.start();

        DriverManagerDataSource dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterAll
    static void stopTheStack() {
        if (api != null) {
            api.stop();
        }
        KEYCLOAK.stop();
        RISK_CHECK.stop();
        POSTGRES.stop();
        NETWORK.close();
    }

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc); // the image's own Flyway migrations created the schema
    }

    @Test
    void ashaSignsInMovesMoneyAndARetryWithTheSameKeyDoesNotMoveItTwice() throws Exception {
        String token = login("asha", "asha-demo-only");
        String key = UUID.randomUUID().toString();

        HttpResponse<String> first = transfer(token, key);
        HttpResponse<String> retry = transfer(token, key);

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(first.headers().firstValue("Idempotent-Replayed")).hasValue("false");
        assertThat(retry.statusCode()).isEqualTo(201);
        assertThat(retry.headers().firstValue("Idempotent-Replayed")).hasValue("true");
        assertThat(json.readTree(retry.body()).get("id")).isEqualTo(json.readTree(first.body()).get("id"));
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("75.00");
        assertThat(RISK_CHECK.assessmentCalls()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void ashaCannotSeeBensAccountAndTheAnswerDoesNotSayItExists() throws Exception {
        String token = login("asha", "asha-demo-only");

        HttpResponse<String> response = http.send(HttpRequest.newBuilder(apiUri("/api/v1/accounts/" + BEN_USD))
                .header("Authorization", "Bearer " + token).GET().build(), BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        JsonNode problem = json.readTree(response.body());
        assertThat(problem.get("traceId").asString()).matches("[0-9a-f]{32}");
    }

    @Test
    void withoutATokenNothingIsServedAndTheManagementPortStaysSeparate() throws Exception {
        HttpResponse<String> anonymous = http.send(HttpRequest.newBuilder(apiUri("/api/v1/accounts")).GET().build(),
                BodyHandlers.ofString());
        HttpResponse<String> actuatorOnApiPort = http.send(
                HttpRequest.newBuilder(apiUri("/actuator/health")).GET().build(), BodyHandlers.ofString());

        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(anonymous.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(
                value -> assertThat(value).startsWith("Bearer"));
        // Actuator lives on 8081 in prod; on the public port the path is just another denied URL.
        assertThat(actuatorOnApiPort.statusCode()).isIn(401, 403, 404);
    }

    // ---------------------------------------------------------------- helpers

    private HttpResponse<String> transfer(String token, String key) throws Exception {
        String body = """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"25.00","currency":"USD","reference":"smoke"}
                """.formatted(ASHA_USD, BEN_USD);
        return http.send(HttpRequest.newBuilder(apiUri("/api/v1/transfers"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(BodyPublishers.ofString(body)).build(), BodyHandlers.ofString());
    }

    private static String login(String username, String password) {
        return KeycloakLogin.accessToken(URI.create(realm()), "finflow-web", WEB_CLIENT_CALLBACK, username, password);
    }

    private static String realm() {
        return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080) + "/realms/finflow";
    }

    private static URI apiUri(String path) {
        return URI.create("http://" + api.getHost() + ":" + api.getMappedPort(8080) + path);
    }
}
