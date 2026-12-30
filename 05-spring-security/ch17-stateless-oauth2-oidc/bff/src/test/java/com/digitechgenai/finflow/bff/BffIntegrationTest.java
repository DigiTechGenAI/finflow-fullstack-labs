package com.digitechgenai.finflow.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sun.net.httpserver.HttpServer;

/**
 * The BFF end to end: a real Keycloak login through the BFF, a session cookie in the "browser", and a
 * stand-in for the FinFlow API that records exactly what the BFF sends it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@Testcontainers
class BffIntegrationTest {

    /** Keycloak only redirects to registered URIs, so the BFF gets a fixed port, written into the realm. */
    private static final int BFF_PORT = freePort();
    private static final String BFF = "http://localhost:" + BFF_PORT;
    private static final FakeFinflowApi API = new FakeFinflowApi();

    @Container
    static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.2")
            .withCommand("start-dev", "--import-realm")
            .withEnv("KC_HEALTH_ENABLED", "true")
            .withCopyToContainer(Transferable.of(realmFor(BFF)), "/opt/keycloak/data/import/finflow-realm.json")
            .withExposedPorts(8080, 9000)
            .waitingFor(Wait.forHttp("/health/ready").forPort(9000))
            .withStartupTimeout(Duration.ofMinutes(4));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("server.port", () -> BFF_PORT);
        registry.add("spring.security.oauth2.client.provider.keycloak.issuer-uri",
                () -> "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080) + "/realms/finflow");
        registry.add("spring.security.oauth2.client.registration.keycloak.client-secret", () -> "bff-local-only-not-a-secret");
        registry.add("finflow.bff.api-base-url", API::baseUrl);
    }

    @AfterAll
    static void stopApi() {
        API.stop();
    }

    private final Browser browser = new Browser();

    @BeforeEach
    void reset() {
        API.calls.clear();
    }

    @Test
    void anApiCallWithoutASessionIs401NotARedirect() throws Exception {
        HttpResponse<String> response = browser.get("/api/v1/accounts");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(API.calls).isEmpty();

        // And that refused call is not replayed as a page after signing in (found in the hand check).
        browser.login("asha", "asha-demo-only");
        assertThat(browser.afterLoginLocation).isEqualTo("/");          // before the fix: /api/v1/accounts?continue
    }

    @Test
    void theBrowserGetsAnHttpOnlySessionCookieAndNeverAToken() throws Exception {
        List<String> setCookies = browser.login("asha", "asha-demo-only");

        String session = setCookies.stream().filter(c -> c.startsWith("FINFLOW_SESSION=")).reduce((a, b) -> b).orElseThrow();
        assertThat(session).contains("HttpOnly").contains("SameSite=Lax");

        HttpResponse<String> accounts = browser.get("/api/v1/accounts");
        assertThat(accounts.statusCode()).isEqualTo(200);
        // Nothing the browser received in the login or the API call looks like a JWT.
        assertThat(String.join("\n", setCookies) + accounts.body() + accounts.headers().map()).doesNotContain("eyJ");
    }

    @Test
    void theBffCallsTheApiWithTheUsersTokenAndNotWithTheCookie() throws Exception {
        browser.login("asha", "asha-demo-only");

        assertThat(browser.get("/api/v1/accounts?size=5").statusCode()).isEqualTo(200);

        Call call = API.calls.getFirst();
        assertThat(call.method()).isEqualTo("GET");
        assertThat(call.pathAndQuery()).isEqualTo("/api/v1/accounts?size=5");
        assertThat(call.header("Cookie")).isNull();
        String token = call.header("Authorization").substring("Bearer ".length());
        String claims = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        assertThat(claims).contains("\"preferred_username\":\"asha\"").contains("finflow-api");
    }

    @Test
    void aPostWithoutTheCsrfTokenIsRefusedBeforeTheApiSeesIt() throws Exception {
        browser.login("asha", "asha-demo-only");

        HttpResponse<String> response = browser.post("/api/v1/transfers", "{}", false);

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(API.calls).isEmpty();
    }

    @Test
    void aPostWithTheCsrfTokenIsPassedOnWithItsHeaders() throws Exception {
        browser.login("asha", "asha-demo-only");
        browser.get("/api/v1/accounts");                       // any response may set XSRF-TOKEN
        assertThat(browser.cookie("XSRF-TOKEN")).as("XSRF-TOKEN cookie").isNotNull();

        HttpResponse<String> response = browser.post("/api/v1/transfers", "{\"amount\":\"25.00\"}", true);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.headers().firstValue("Location")).hasValue("/api/v1/transfers/t-1");
        Call call = API.calls.getLast();
        assertThat(call.method()).isEqualTo("POST");
        assertThat(call.body()).isEqualTo("{\"amount\":\"25.00\"}");
        assertThat(call.header("Idempotency-Key")).isEqualTo("6d0f3a2e-1b7c-4e9a-8f51-c2d4e6a8b0f3");
        assertThat(call.header("X-XSRF-TOKEN")).as("the CSRF token stays at the BFF").isNull();
    }

    @Test
    void theApisErrorsReachTheBrowserUnchanged() throws Exception {
        browser.login("asha", "asha-demo-only");

        HttpResponse<String> response = browser.get("/api/v1/accounts/missing");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(response.body()).contains("account-not-found");
    }

    @Test
    void logoutEndsTheSessionHereAndAtKeycloak() throws Exception {
        browser.login("asha", "asha-demo-only");
        browser.get("/api/v1/accounts");

        HttpResponse<String> logout = browser.post("/logout", "", true);

        // 202, not 302: the app reads Location and sends the browser to Keycloak to end its session there too.
        assertThat(logout.statusCode()).isEqualTo(202);
        assertThat(logout.headers().firstValue("Location").orElseThrow())
                .contains("/realms/finflow/protocol/openid-connect/logout")
                .contains("id_token_hint=");
        assertThat(browser.get("/api/v1/accounts").statusCode()).isEqualTo(401);
    }

    // ------------------------------------------------------------------ test plumbing

    /** A minimal browser: follows the login redirects by hand and keeps cookies per host. */
    private static final class Browser {

        private static final Pattern LOGIN_FORM = Pattern.compile("<form id=\"kc-form-login\"[^>]*action=\"([^\"]+)\"");

        private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        private final Map<String, String> bffCookies = new LinkedHashMap<>();
        /** Where the BFF sent the browser at the end of the last login. */
        private String afterLoginLocation;

        /** Signs in through the BFF; returns every Set-Cookie the BFF sent during the login. */
        List<String> login(String username, String password) throws Exception {
            List<String> setCookies = new CopyOnWriteArrayList<>();
            HttpResponse<String> start = send(HttpRequest.newBuilder(URI.create(BFF + "/oauth2/authorization/keycloak")), setCookies);
            URI authorize = URI.create(start.headers().firstValue("Location").orElseThrow());

            HttpResponse<String> loginPage = http.send(HttpRequest.newBuilder(authorize).build(), HttpResponse.BodyHandlers.ofString());
            String keycloakCookies = loginPage.headers().allValues("Set-Cookie").stream()
                    .map(c -> c.substring(0, c.indexOf(';'))).collect(Collectors.joining("; "));
            Matcher action = LOGIN_FORM.matcher(loginPage.body());
            assertThat(action.find()).as("Keycloak login form").isTrue();
            HttpResponse<String> afterLogin = http.send(HttpRequest.newBuilder(URI.create(action.group(1).replace("&amp;", "&")))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Cookie", keycloakCookies)
                    .POST(HttpRequest.BodyPublishers.ofString("username=" + enc(username) + "&password=" + enc(password)))
                    .build(), HttpResponse.BodyHandlers.ofString());
            URI callback = URI.create(afterLogin.headers().firstValue("Location")
                    .orElseThrow(() -> new IllegalStateException("Keycloak login failed: " + afterLogin.statusCode())));
            assertThat(callback.toString()).startsWith(BFF + "/login/oauth2/code/keycloak");

            HttpResponse<String> done = send(HttpRequest.newBuilder(callback), setCookies);
            assertThat(done.statusCode()).as("BFF callback: %s", done.headers().map()).isEqualTo(302);
            afterLoginLocation = done.headers().firstValue("Location").orElseThrow();
            return setCookies;
        }

        HttpResponse<String> get(String path) throws Exception {
            return send(HttpRequest.newBuilder(URI.create(BFF + path)), null);
        }

        HttpResponse<String> post(String path, String body, boolean withCsrfToken) throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(BFF + path))
                    .header("Content-Type", "application/json")
                    .header("Idempotency-Key", "6d0f3a2e-1b7c-4e9a-8f51-c2d4e6a8b0f3")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (withCsrfToken) {
                request.header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"));      // what Angular's HttpClient does
            }
            return send(request, null);
        }

        String cookie(String name) {
            return bffCookies.get(name);
        }

        private HttpResponse<String> send(HttpRequest.Builder request, List<String> setCookies) throws Exception {
            if (!bffCookies.isEmpty()) {
                request.header("Cookie", bffCookies.entrySet().stream()
                        .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; ")));
            }
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            for (String setCookie : response.headers().allValues("Set-Cookie")) {
                if (setCookies != null) {
                    setCookies.add(setCookie);
                }
                String pair = setCookie.substring(0, setCookie.indexOf(';') < 0 ? setCookie.length() : setCookie.indexOf(';'));
                String[] parts = pair.split("=", 2);
                if (parts[1].isEmpty() || setCookie.contains("Max-Age=0")) {
                    bffCookies.remove(parts[0]);
                } else {
                    bffCookies.put(parts[0], parts[1]);
                }
            }
            return response;
        }

        private static String enc(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
    }

    record Call(String method, String pathAndQuery, Map<String, List<String>> headers, String body) {
        String header(String name) {
            return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name))
                    .map(e -> e.getValue().getFirst()).findFirst().orElse(null);
        }
    }

    /** Stands in for the FinFlow API and records every call it receives. */
    private static final class FakeFinflowApi {

        final List<Call> calls = new CopyOnWriteArrayList<>();
        private final HttpServer server;

        FakeFinflowApi() {
            try {
                server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
            server.createContext("/", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                calls.add(new Call(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                        Map.copyOf(exchange.getRequestHeaders()), body));
                String path = exchange.getRequestURI().getPath();
                int status;
                String response;
                if (path.equals("/api/v1/transfers") && exchange.getRequestMethod().equals("POST")) {
                    status = 201;
                    response = "{\"id\":\"t-1\",\"status\":\"COMPLETED\"}";
                    // Absolute, built from its own address, as the real FinFlow API does.
                    exchange.getResponseHeaders().set("Location", baseUrl() + "/api/v1/transfers/t-1");
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                } else if (path.equals("/api/v1/accounts/missing")) {
                    status = 404;
                    response = "{\"type\":\"https://finflow.example/problems/account-not-found\",\"status\":404}";
                    exchange.getResponseHeaders().set("Content-Type", "application/problem+json");
                } else {
                    status = 200;
                    response = "[{\"id\":\"aaaaaaaa-0000-4000-8000-000000000001\",\"currency\":\"USD\"}]";
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                }
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        void stop() {
            server.stop(0);
        }
    }

    private static byte[] realmFor(String bffOrigin) {
        try {
            return Files.readString(Path.of("../keycloak/finflow-realm.json"))
                    .replace("http://localhost:8090", bffOrigin)
                    .getBytes(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
