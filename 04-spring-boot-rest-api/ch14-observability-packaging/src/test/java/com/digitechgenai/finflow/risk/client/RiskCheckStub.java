package com.digitechgenai.finflow.risk.client;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * A real HTTP server that plays the risk-check service in tests (JDK built-in server, no extra
 * dependency). Real sockets matter here: timeouts and retries cannot be tested with a mock.
 * Answers APPROVE unless a test queues other responses.
 */
public final class RiskCheckStub implements AutoCloseable {

    /** One canned answer: status, body and how long to wait before sending it. */
    public record Response(int status, String body, Duration delay) {

        public static Response approve() {
            return new Response(200, "{\"decision\":\"APPROVE\"}", Duration.ZERO);
        }

        public static Response decline(String reasonCode) {
            return new Response(200, "{\"decision\":\"DECLINE\",\"reasonCode\":\"" + reasonCode + "\"}", Duration.ZERO);
        }

        public static Response status(int status) {
            return new Response(status, "{}", Duration.ZERO);
        }

        public static Response approveAfter(Duration delay) {
            return new Response(200, "{\"decision\":\"APPROVE\"}", delay);
        }
    }

    /** What the stub received, for assertions. */
    public record Received(String body, String apiKey, String traceparent) {
    }

    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Deque<Response> queued = new ArrayDeque<>();
    private final List<Received> received = new CopyOnWriteArrayList<>();

    public RiskCheckStub() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 200);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        server.createContext("/v1/assessments", this::handle);
        server.setExecutor(executor);
        server.start();
    }

    public URI baseUrl() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    /** Queue answers for the next calls, in order; afterwards the stub approves again. */
    public synchronized void respondWith(Response... responses) {
        queued.addAll(List.of(responses));
    }

    public List<Received> received() {
        return List.copyOf(received);
    }

    public synchronized void reset() {
        queued.clear();
        received.clear();
    }

    private synchronized Response next() {
        Response response = queued.poll();
        return response != null ? response : Response.approve();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        received.add(new Received(body, exchange.getRequestHeaders().getFirst("X-Api-Key"),
                exchange.getRequestHeaders().getFirst("traceparent")));
        Response response = next();
        try {
            Thread.sleep(response.delay());
            byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            // The client gave up (read timeout) and closed the connection. Expected in timeout tests.
        } finally {
            exchange.close();
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
