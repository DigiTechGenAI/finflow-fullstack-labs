package com.digitechgenai.finflow.risk.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumer contract between FinFlow's risk-check client and the simulator that stands in for the
 * real service. The mapping files in risk-check-sim/mappings ARE the contract: the client must
 * reach every one of them, understand every answer they give, and send what they expect.
 * No Spring context: the production client is built with its own configuration class.
 */
class RiskCheckContractIntegrationTest {

    /** Each shipped mapping file, the reference that selects it, and what the client must make of it. */
    private static final Map<String, String> REFERENCE_FOR_MAPPING = Map.of(
            "approve.json", "rent",
            "decline.json", "simulate-decline",
            "outage.json", "simulate-outage",
            "slow.json", "simulate-slow");

    /** The decisions RiskCheckClient understands; anything else fails closed. */
    private static final Set<String> UNDERSTOOD_DECISIONS = Set.of("APPROVE", "DECLINE");

    private static final WireMockRiskCheck SIMULATOR = new WireMockRiskCheck();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static RiskCheckClient client;

    @BeforeAll
    static void start() {
        SIMULATOR.start();
        RiskCheckProperties properties = new RiskCheckProperties(SIMULATOR.baseUrl(), Duration.ofMillis(500),
                Duration.ofSeconds(2), "contract-test-key");
        RiskCheckClientConfiguration configuration = new RiskCheckClientConfiguration();
        client = new RiskCheckClient(configuration.riskCheckRestClient(RestClient.builder(), properties),
                configuration.riskCheckRetryTemplate(new SimpleMeterRegistry()));
    }

    @AfterAll
    static void stop() {
        SIMULATOR.stop();
    }

    @AfterEach
    void reset() {
        SIMULATOR.reset();
    }

    @Test
    void everyShippedMappingIsCoveredByThisContract() throws IOException {
        try (Stream<Path> files = Files.list(WireMockRiskCheck.MAPPINGS)) {
            assertThat(files.map(file -> file.getFileName().toString()))
                    .as("a new mapping file needs a row in REFERENCE_FOR_MAPPING and a case below")
                    .containsExactlyInAnyOrderElementsOf(REFERENCE_FOR_MAPPING.keySet());
        }
    }

    @Test
    void everyDecisionTheSimulatorCanGiveIsOneTheClientUnderstands() throws IOException {
        // Every file in the folder, not only the known ones: a new mapping must not escape this check.
        List<String> files;
        try (Stream<Path> listed = Files.list(WireMockRiskCheck.MAPPINGS)) {
            files = listed.map(file -> file.getFileName().toString()).toList();
        }
        for (String file : files) {
            JsonNode response = mapping(file).get("response");
            JsonNode body = response.get("jsonBody");
            if (response.get("status").asInt() == 200) {
                assertThat(body.get("decision").asString()).as(file).isIn(UNDERSTOOD_DECISIONS);
                if (body.get("decision").asString().equals("DECLINE")) {
                    assertThat(body.has("reasonCode")).as(file + " declines with a reason").isTrue();
                }
            }
        }
    }

    @Test
    void theClientReachesEveryMappingAndReadsItsAnswer() {
        assertThat(client.assess(request("rent")).approved()).isTrue();

        RiskDecision declined = client.assess(request("simulate-decline"));
        assertThat(declined.approved()).isFalse();
        assertThat(declined.reasonCode()).isEqualTo("simulated-decline");

        assertThatThrownBy(() -> client.assess(request("simulate-outage")))
                .isInstanceOf(RiskCheckUnavailableException.class);
        assertThatThrownBy(() -> client.assess(request("simulate-slow")))
                .isInstanceOf(RiskCheckUnavailableException.class);

        // Every call the client made matched a mapping: none fell through to WireMock's 404.
        List<JsonNode> journal = SIMULATOR.journal();
        assertThat(journal).hasSize(1 + 1 + 2 + 2); // outage and slow are retried once
        assertThat(journal).allSatisfy(entry -> assertThat(entry.get("wasMatched").asBoolean()).isTrue());
    }

    @Test
    void theClientSendsExactlyTheFieldsTheContractNamesWithMoneyAsADecimalString() {
        client.assess(request("rent"));

        JsonNode logged = SIMULATOR.journal().getFirst().get("request");
        JsonNode body = JSON.readTree(logged.get("body").asString());
        assertThat(body.propertyNames()).containsExactlyInAnyOrder(
                "customerId", "sourceAccountId", "destinationAccountId", "amount", "currency", "reference");
        assertThat(body.get("amount").isString()).as("amount must be a JSON string, never a number").isTrue();
        assertThat(body.get("amount").asString()).isEqualTo("25.00");
        assertThat(body.get("currency").asString()).isEqualTo("USD");
        assertThat(logged.get("headers").get("X-Api-Key").asString()).isEqualTo("contract-test-key");
        assertThat(logged.get("headers").get("Content-Type").asString()).startsWith("application/json");
    }

    @Test
    void theSimulatorLikeTheRealServiceRefusesACallWithoutTheApiKey() throws Exception {
        var http = java.net.http.HttpClient.newHttpClient();
        var call = java.net.http.HttpRequest.newBuilder(URI.create(SIMULATOR.baseUrl() + "/v1/assessments"))
                .header("Content-Type", "application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"reference\":\"rent\"}"))
                .build();

        var response = http.send(call, java.net.http.HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404); // no mapping matches: the key is part of the contract
    }

    private static RiskAssessmentRequest request(String reference) {
        return new RiskAssessmentRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "25.00", "USD",
                reference);
    }

    private static JsonNode mapping(String file) throws IOException {
        return JSON.readTree(Files.readString(WireMockRiskCheck.MAPPINGS.resolve(file)));
    }
}
