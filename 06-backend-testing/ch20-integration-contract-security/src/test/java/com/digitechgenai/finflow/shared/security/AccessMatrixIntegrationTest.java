package com.digitechgenai.finflow.shared.security;

import static com.digitechgenai.finflow.FinflowTestData.ADAM_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.TINA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;

import tools.jackson.databind.json.JsonMapper;

/**
 * Scenarios 3 and 8 over HTTP: every endpoint, called by every kind of caller, through the whole
 * stack (token validation, URL rules, method security, the access policy, the database).
 * The rows are read from a table a reviewer can check at a glance; the list of endpoints is read
 * from Spring MVC itself, so an endpoint added without a row fails {@link #everyEndpointHasARow()}.
 *
 * <p>Targets: Asha's USD account and Asha (branch BR-EAST), and a transfer Asha made.
 * Callers: no token, Asha (owner), Ben (another customer, BR-WEST), Tina as a BR-EAST teller,
 * Tina as a BR-WEST teller, Adam (admin).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class AccessMatrixIntegrationTest {

    private static final List<String> CALLERS = List.of("anonymous", "asha", "ben", "tellerEast", "tellerWest", "admin");

    /**
     * Expected HTTP status for each endpoint and caller. 404 where the caller may use the endpoint
     * but not this record: FinFlow never confirms that someone else's account exists.
     */
    private static final String MATRIX = """
            endpoint                                        anonymous asha ben tellerEast tellerWest admin
            GET  /api/v1/accounts                           401       200  200 403        403        403
            GET  /api/v1/accounts/{accountId}               401       200  404 200        404        403
            GET  /api/v1/accounts/{accountId}/transactions  401       200  404 200        404        403
            GET  /api/v1/teller/customers/{customerId}/accounts 401   403  403 200        404        403
            POST /api/v1/admin/accounts/{accountId}/freeze  401       403  403 403        403        200
            GET  /api/v1/admin/audit-events                 401       403  403 403        403        200
            POST /api/v1/transfers                          401       201  404 403        403        403
            GET  /api/v1/transfers/{transferId}             401       200  404 403        403        403
            GET  /api/v1/transfer-policy                    401       200  200 200        200        200
            """;

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    private UUID ashasTransfer;

    @BeforeEach
    void resetData() throws Exception {
        FinflowTestData.reset(jdbc);
        MockHttpServletResponse created = postTransfer(bearerFor(ASHA));
        assertThat(created.getStatus()).isEqualTo(201);
        ashasTransfer = UUID.fromString(json.readTree(created.getContentAsString()).get("id").asString());
    }

    @Test
    void everyEndpointHasARow() {
        Set<String> served = new TreeSet<>();
        handlerMapping.getHandlerMethods().keySet().forEach(info -> info.getMethodsCondition().getMethods()
                .forEach(method -> info.getPathPatternsCondition().getPatternValues()
                        .forEach(path -> served.add(method + " " + path))));
        served.removeIf(endpoint -> endpoint.endsWith(" /error"));

        assertThat(served).as("endpoints served by the application vs rows in MATRIX")
                .containsExactlyInAnyOrderElementsOf(expectations().keySet());
    }

    static Stream<Arguments> cells() {
        List<Arguments> cells = new ArrayList<>();
        expectations().forEach((endpoint, statuses) -> {
            for (int i = 0; i < CALLERS.size(); i++) {
                cells.add(Arguments.of(endpoint, CALLERS.get(i), statuses.get(i)));
            }
        });
        return cells.stream();
    }

    @ParameterizedTest(name = "{0} as {1} -> {2}")
    @MethodSource("cells")
    void callerGetsExactlyTheExpectedStatus(String endpoint, String caller, int expected) {
        int transfersBefore = count(jdbc, "transfer");

        MockHttpServletResponse response = call(endpoint, bearer(caller));

        assertThat(response.getStatus()).isEqualTo(expected);
        if (expected >= 400) {
            // A refused call changes nothing: no money moves, no account is frozen.
            assertThat(count(jdbc, "transfer")).isEqualTo(transfersBefore);
            assertThat(balanceOf(jdbc, BEN_USD)).isEqualByComparingTo("125.00");
            assertThat(jdbc.queryForObject("select status from account where id = ?", String.class, ASHA_USD))
                    .isEqualTo("ACTIVE");
            assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        }
    }

    // ---------------------------------------------------------------- the table

    /** "GET /api/v1/accounts" -> [401, 200, 200, 403, 403, 403], in CALLERS order. */
    private static Map<String, List<Integer>> expectations() {
        Map<String, List<Integer>> rows = new LinkedHashMap<>();
        MATRIX.lines().skip(1).filter(line -> !line.isBlank()).forEach(line -> {
            String[] cells = line.trim().split("\\s+");
            List<Integer> statuses = Arrays.stream(cells, 2, cells.length).map(Integer::valueOf).toList();
            if (statuses.size() != CALLERS.size()) {
                throw new IllegalStateException("Row needs one status per caller: " + line);
            }
            rows.put(cells[0] + " " + cells[1], statuses);
        });
        return rows;
    }

    // ---------------------------------------------------------------- callers and calls

    private static String bearer(String caller) {
        return switch (caller) {
            case "anonymous" -> null;
            case "asha" -> bearerFor(ASHA);
            case "ben" -> bearerFor(BEN);
            case "tellerEast" -> "Bearer " + TestTokens.token().subject(TINA_SUBJECT).roles("TELLER")
                    .groups("/branches/BR-EAST").compact();
            case "tellerWest" -> "Bearer " + TestTokens.token().subject(TINA_SUBJECT).roles("TELLER")
                    .groups("/branches/BR-WEST").compact();
            case "admin" -> TestTokens.bearer(ADAM_SUBJECT, "ADMIN");
            default -> throw new IllegalArgumentException(caller);
        };
    }

    private MockHttpServletResponse call(String endpoint, String bearer) {
        String[] parts = endpoint.split(" ");
        String path = parts[1]
                .replace("{accountId}", ASHA_USD.toString())
                .replace("{customerId}", ASHA.toString())
                .replace("{transferId}", ashasTransfer.toString());
        return switch (endpoint) {
            case "POST /api/v1/transfers" -> postTransfer(bearer);
            case "POST /api/v1/admin/accounts/{accountId}/freeze" -> send(mvc.post().uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"reasonCode\":\"SUSPECTED_FRAUD\",\"caseReference\":\"CASE-2001\"}"), bearer);
            default -> send(mvc.get().uri(path), bearer);
        };
    }

    /** Asha's USD account pays Ben 25.00: whoever calls, the source is always Asha's account. */
    private MockHttpServletResponse postTransfer(String bearer) {
        return send(mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("""
                        {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"25.00","currency":"USD"}
                        """.formatted(ASHA_USD, BEN_USD)), bearer);
    }

    private static MockHttpServletResponse send(MockMvcTester.MockMvcRequestBuilder request, String bearer) {
        if (bearer != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, bearer);
        }
        return request.exchange().getResponse();
    }
}
