package com.digitechgenai.finflow.risk.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The risk-check simulator from compose.yaml, started by Testcontainers: the same WireMock image
 * and the same mapping files (risk-check-sim/mappings), so the tests and the local stack cannot
 * drift apart. Tests add short-lived stubs and read the request journal through WireMock's admin
 * API over plain HTTP; no WireMock library is on the classpath.
 */
public final class WireMockRiskCheck extends GenericContainer<WireMockRiskCheck> {

    /** Same tag as compose.yaml. */
    public static final String IMAGE = "wiremock/wiremock:3.13.2";
    public static final Path MAPPINGS = Path.of("risk-check-sim", "mappings");

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final List<String> addedStubs = new ArrayList<>();

    public WireMockRiskCheck() {
        super(DockerImageName.parse(IMAGE));
        withExposedPorts(8080);
        withCopyFileToContainer(MountableFile.forHostPath(MAPPINGS), "/home/wiremock/mappings");
        waitingFor(Wait.forHttp("/__admin/mappings").forStatusCode(200));
    }

    public URI baseUrl() {
        return URI.create("http://" + getHost() + ":" + getMappedPort(8080));
    }

    /** Adds a stub for this test only (POST /__admin/mappings); {@link #reset()} removes it. */
    public synchronized void stub(String mappingJson) {
        JsonNode created = json.readTree(send("POST", "/__admin/mappings", mappingJson));
        addedStubs.add(created.get("id").asString());
    }

    /** Number of calls the simulator received on the assessment endpoint (POST /__admin/requests/count). */
    public int assessmentCalls() {
        String criteria = """
                {"method":"POST","url":"/v1/assessments"}""";
        return json.readTree(send("POST", "/__admin/requests/count", criteria)).get("count").asInt();
    }

    /** The request journal (GET /__admin/requests), newest first. */
    public List<JsonNode> journal() {
        List<JsonNode> requests = new ArrayList<>();
        json.readTree(send("GET", "/__admin/requests", null)).get("requests").forEach(requests::add);
        return requests;
    }

    /** Removes this test's stubs, empties the journal and puts every scenario back to "Started". */
    public synchronized void reset() {
        for (String id : addedStubs) {
            send("DELETE", "/__admin/mappings/" + id, null);
        }
        addedStubs.clear();
        send("DELETE", "/__admin/requests", null);
        send("POST", "/__admin/scenarios/reset", null);
    }

    private String send(String method, String path, String body) {
        HttpRequest request = HttpRequest.newBuilder(baseUrl().resolve(path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body))
                .build();
        try {
            var response = http.send(request, BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                throw new IllegalStateException(method + " " + path + " answered " + response.statusCode()
                        + ": " + response.body());
            }
            return response.body();
        } catch (IOException ex) {
            throw new IllegalStateException("WireMock admin call failed: " + method + " " + path, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
