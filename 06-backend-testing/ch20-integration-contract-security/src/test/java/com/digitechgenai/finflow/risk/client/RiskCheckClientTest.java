package com.digitechgenai.finflow.risk.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.UUID;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.digitechgenai.finflow.risk.client.RiskCheckStub.Response;

/**
 * The risk-check client against a real HTTP server: real sockets, real timeouts, real retries.
 * No Spring context; the client is assembled from its configuration class.
 */
class RiskCheckClientTest {

    // Not lower: the first call in a cold JVM took about 700 ms in our runs, and a 300 ms timeout
    // turned that into a retry, which made the retry assertions flaky.
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(1);

    private final RiskCheckStub stub = new RiskCheckStub();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private RiskCheckClient client;

    @BeforeEach
    void createClient() {
        var properties = new RiskCheckProperties(stub.baseUrl(), Duration.ofSeconds(1), READ_TIMEOUT, "test-key");
        var configuration = new RiskCheckClientConfiguration();
        client = new RiskCheckClient(configuration.riskCheckRestClient(RestClient.builder(), properties),
                configuration.riskCheckRetryTemplate(meters));
    }

    @AfterEach
    void stopStub() {
        stub.close();
    }

    private static RiskAssessmentRequest request() {
        return new RiskAssessmentRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "25.00", "USD", "Rent");
    }

    private double retries() {
        return meters.counter("finflow.risk.check.retries").count();
    }

    @Test
    void approvalSendsTheApiKeyAndTheAmountAsAString() {
        assertThat(client.assess(request())).isEqualTo(RiskDecision.approve());

        assertThat(stub.received()).singleElement().satisfies(received -> {
            assertThat(received.apiKey()).isEqualTo("test-key");
            assertThat(received.body()).contains("\"amount\":\"25.00\"").contains("\"currency\":\"USD\"");
        });
    }

    @Test
    void declineCarriesTheReasonCode() {
        stub.respondWith(Response.decline("velocity-rule-7"));

        assertThat(client.assess(request())).isEqualTo(RiskDecision.decline("velocity-rule-7"));
    }

    @Test
    void aServerErrorIsRetriedOnce() {
        stub.respondWith(Response.status(503));

        assertThat(client.assess(request()).approved()).isTrue();
        assertThat(stub.received()).hasSize(2);
        assertThat(retries()).isEqualTo(1.0);
    }

    @Test
    void twoTimeoutsMakeTheCheckUnavailable() {
        stub.respondWith(Response.approveAfter(Duration.ofSeconds(3)), Response.approveAfter(Duration.ofSeconds(3)));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.assess(request()))
                .isInstanceOf(RiskCheckUnavailableException.class)
                .hasRootCauseInstanceOf(HttpTimeoutException.class);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(stub.received()).hasSize(2);
        // Two read timeouts plus the retry delay: bounded, not "as long as the server likes".
        assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void aClientErrorIsNotRetried() {
        stub.respondWith(Response.status(401));

        assertThatThrownBy(() -> client.assess(request())).isInstanceOf(RiskCheckUnavailableException.class);
        assertThat(stub.received()).hasSize(1);
        assertThat(retries()).isZero();
    }

    @Test
    void anUnknownDecisionIsNotAnApproval() {
        stub.respondWith(new Response(200, "{\"decision\":\"MAYBE\"}", Duration.ZERO));

        assertThatThrownBy(() -> client.assess(request()))
                .isInstanceOf(RiskCheckUnavailableException.class)
                .hasMessage("Unrecognised risk decision: MAYBE");
    }

    @Test
    void aRefusedConnectionIsRetriedAndThenUnavailable() {
        int port = stub.baseUrl().getPort();
        stub.close(); // nothing listens on the port any more
        var properties = new RiskCheckProperties(URI.create("http://127.0.0.1:" + port), Duration.ofMillis(300),
                READ_TIMEOUT, "test-key");
        var configuration = new RiskCheckClientConfiguration();
        var unreachable = new RiskCheckClient(configuration.riskCheckRestClient(RestClient.builder(), properties),
                configuration.riskCheckRetryTemplate(meters));

        assertThatThrownBy(() -> unreachable.assess(request())).isInstanceOf(RiskCheckUnavailableException.class);
        assertThat(retries()).isEqualTo(1.0);
    }
}
