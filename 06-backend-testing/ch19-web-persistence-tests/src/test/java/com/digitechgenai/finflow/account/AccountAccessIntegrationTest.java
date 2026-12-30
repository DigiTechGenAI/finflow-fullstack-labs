package com.digitechgenai.finflow.account;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN;
import static com.digitechgenai.finflow.FinflowTestData.BEN_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.NORA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.TINA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.ADAM_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.application.AccountQueries;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.risk.client.RiskCheckStub;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.transfer.application.TransferService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Object-level authorization (OWASP API1, FinFlow scenario 3): who may read which account.
 * Real tokens, real filter chain, real method security, real database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@AutoConfigureMetrics
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class AccountAccessIntegrationTest {

    private static final String PROBLEMS = "https://finflow.example/problems/";
    private static final UUID MISSING = UUID.fromString("99999999-9999-4999-8999-999999999999");

    /** One token per kind of caller in the matrix below. */
    private static final Map<String, String> TOKENS = Map.of(
            "asha", TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"),
            "ben", TestTokens.bearer(BEN_SUBJECT, "CUSTOMER"),
            "tina", "Bearer " + TestTokens.token().subject(TINA_SUBJECT).roles("TELLER")
                    .groups("/branches/BR-EAST").compact(),
            "adam", TestTokens.bearer(ADAM_SUBJECT, "ADMIN"));

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    RiskCheckStub riskCheck;

    @Autowired
    AccountQueries accountQueries;

    @Autowired
    TransferService transfers;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
        riskCheck.reset();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------ the matrix

    @ParameterizedTest(name = "{0} GET {1} -> {2}")
    @CsvSource({
            // caller, path,                                                         status
            "asha,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              200",
            "ben,   /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              404",
            "tina,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              200",
            "adam,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              403",
            "none,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              401",
            "asha,  /api/v1/accounts/bbbbbbbb-0000-4000-8000-000000000001,              404",
            "ben,   /api/v1/accounts/bbbbbbbb-0000-4000-8000-000000000001,              200",
            "tina,  /api/v1/accounts/bbbbbbbb-0000-4000-8000-000000000001,              404",
            "asha,  /api/v1/accounts/99999999-9999-4999-8999-999999999999,              404",
            "tina,  /api/v1/accounts/99999999-9999-4999-8999-999999999999,              404",
            "asha,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001/transactions, 200",
            "ben,   /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001/transactions, 404",
            "tina,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001/transactions, 200",
            "tina,  /api/v1/accounts/bbbbbbbb-0000-4000-8000-000000000001/transactions, 404",
            "adam,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001/transactions, 403",
            "asha,  /api/v1/accounts,                                                   200",
            "tina,  /api/v1/accounts,                                                   403",
            "adam,  /api/v1/accounts,                                                   403",
            "tina,  /api/v1/teller/customers/11111111-1111-4111-8111-111111111111/accounts, 200",
            "tina,  /api/v1/teller/customers/22222222-2222-4222-8222-222222222222/accounts, 404",
            "tina,  /api/v1/teller/customers/99999999-9999-4999-8999-999999999999/accounts, 404",
            "asha,  /api/v1/teller/customers/11111111-1111-4111-8111-111111111111/accounts, 403",
            "adam,  /api/v1/teller/customers/11111111-1111-4111-8111-111111111111/accounts, 403",
            "asha,  /api/v1/admin/audit-events,                                         403",
            "tina,  /api/v1/admin/audit-events,                                         403",
            "adam,  /api/v1/admin/audit-events,                                         200",
    })
    void accessMatrix(String caller, String path, int expectedStatus) {
        assertThat(get(caller, path).getStatus()).isEqualTo(expectedStatus);
    }

    // ------------------------------------------------------------------ 404, not 403

    @Test
    void notYoursAndDoesNotExistLookTheSame() throws Exception {
        JsonNode notYours = body(get("asha", "/api/v1/accounts/" + BEN_USD));
        JsonNode missing = body(get("asha", "/api/v1/accounts/" + MISSING));

        for (String field : List.of("type", "title", "status")) {
            assertThat(notYours.get(field)).isEqualTo(missing.get(field));
        }
        assertThat(notYours.get("type").asString()).isEqualTo(PROBLEMS + "account-not-found");
        // The detail repeats only the ID the caller sent, so the two differ in that ID and nothing else.
        assertThat(notYours.get("detail").asString().replace(BEN_USD.toString(), "ID"))
                .isEqualTo(missing.get("detail").asString().replace(MISSING.toString(), "ID"));
        assertThat(notYours.propertyNames()).containsExactlyInAnyOrderElementsOf(missing.propertyNames());
    }

    // ------------------------------------------------------------------ audit

    @Test
    void aDeniedReadIsAuditedWithTheRealReasonAndTheTraceId() throws Exception {
        String traceId = body(get("asha", "/api/v1/accounts/" + BEN_USD)).get("traceId").asString();
        get("asha", "/api/v1/accounts/" + MISSING);

        Map<String, Object> notOwner = auditRow(BEN_USD.toString());
        assertThat(notOwner).containsEntry("actor", ASHA_SUBJECT).containsEntry("action", "ACCOUNT_VIEWED")
                .containsEntry("outcome", "DENIED").containsEntry("correlation_id", traceId);
        assertThat(notOwner.get("metadata").toString()).contains("\"reason\": \"NOT_OWNER\"");
        assertThat(auditRow(MISSING.toString()).get("metadata").toString()).contains("\"reason\": \"NOT_FOUND\"");
    }

    @Test
    void tellerReadsAreAuditedWhenGrantedAndWhenDenied() {
        assertThat(get("tina", "/api/v1/accounts/" + ASHA_USD).getStatus()).isEqualTo(200);
        assertThat(get("tina", "/api/v1/accounts/" + BEN_USD).getStatus()).isEqualTo(404);

        Map<String, Object> granted = auditRow(ASHA_USD.toString());
        assertThat(granted).containsEntry("actor", TINA_SUBJECT).containsEntry("outcome", "SUCCEEDED");
        assertThat(granted.get("metadata").toString()).contains("\"branch\": \"BR-EAST\"");
        assertThat(auditRow(BEN_USD.toString()).get("metadata").toString()).contains("OUTSIDE_BRANCH");
    }

    @Test
    void aCustomersOwnReadsAreNotAudited() {
        assertThat(get("asha", "/api/v1/accounts/" + ASHA_USD).getStatus()).isEqualTo(200);
        assertThat(get("asha", "/api/v1/accounts").getStatus()).isEqualTo(200);

        assertThat(count(jdbc, "audit_event")).isZero();
    }

    // ------------------------------------------------------------------ callers that are refused outright

    @Test
    void aTellerWithoutABranchIsRefused() throws Exception {
        String token = "Bearer " + TestTokens.token().subject(TINA_SUBJECT).roles("TELLER").compact();

        MockHttpServletResponse response = getWith(token, "/api/v1/accounts/" + ASHA_USD);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response).get("type").asString()).isEqualTo(PROBLEMS + "teller-scope-missing");
    }

    @Test
    void aTokenWithTwoFinFlowRolesIsRefused() throws Exception {
        String token = "Bearer " + TestTokens.token().subject(ASHA_SUBJECT).roles("CUSTOMER", "TELLER")
                .groups("/branches/BR-WEST").compact();

        MockHttpServletResponse response = getWith(token, "/api/v1/accounts/" + BEN_USD);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response).get("type").asString()).isEqualTo(PROBLEMS + "caller-role-invalid");
    }

    @Test
    void aCustomerWithoutAProfileIsStill403NotA404() throws Exception {
        MockHttpServletResponse response = getWith(TestTokens.bearer(NORA_SUBJECT, "CUSTOMER"),
                "/api/v1/accounts/" + ASHA_USD);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response).get("type").asString()).isEqualTo(PROBLEMS + "customer-profile-missing");
    }

    // ------------------------------------------------------------------ the data itself

    @Test
    void aCustomerListsOnlyTheirOwnAccounts() throws Exception {
        JsonNode accounts = body(get("asha", "/api/v1/accounts"));

        assertThat(accounts).hasSize(2);
        assertThat(accounts.findValuesAsString("accountNumber")).containsExactly("FF00ASHA0001", "FF00ASHA0002");
        assertThat(accounts.get(0).get("balance").isString()).isTrue();
        assertThat(accounts.get(0).get("balance").asString()).isEqualTo("100.00");
    }

    @Test
    void historyIsPagedWithACursor() throws Exception {
        FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, Money.of("10.00", "USD"), "first");
        FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, Money.of("20.00", "USD"), "second");

        JsonNode first = body(get("asha", "/api/v1/accounts/" + ASHA_USD + "/transactions?size=1"));
        assertThat(first.get("items")).hasSize(1);
        assertThat(first.get("items").get(0).get("amount").asString()).isEqualTo("20.00");

        JsonNode second = body(get("asha", "/api/v1/accounts/" + ASHA_USD + "/transactions?size=1&cursor="
                + first.get("nextCursor").asString()));
        assertThat(second.get("items").get(0).get("amount").asString()).isEqualTo("10.00");
        assertThat(second.get("nextCursor").isNull()).isTrue();
    }

    @Test
    void badPagingInputIs400() throws Exception {
        assertThat(get("asha", "/api/v1/accounts/" + ASHA_USD + "/transactions?size=0").getStatus()).isEqualTo(400);
        MockHttpServletResponse badCursor = get("asha", "/api/v1/accounts/" + ASHA_USD + "/transactions?cursor=nonsense");
        assertThat(badCursor.getStatus()).isEqualTo(400);
        assertThat(body(badCursor).get("type").asString()).isEqualTo(PROBLEMS + "invalid-cursor");
    }

    // ------------------------------------------------------------------ the rule lives in the service

    @Test
    void theRuleHoldsWithoutTheWebLayer() {
        // As if a batch job or a new controller called the service directly, signed in as Ben.
        Jwt jwt = Jwt.withTokenValue("not-used").header("alg", "RS256").subject(BEN_SUBJECT).build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        assertThatThrownBy(() -> accountQueries.account(ASHA_USD)).isInstanceOf(AccountNotFoundException.class);
        assertThat(accountQueries.account(BEN_USD).customerId()).isEqualTo(BEN);
        assertThat(accountQueries.accountsOf(ASHA)).hasSize(2); // own-accounts query trusts its argument: see 16.7
    }

    // ------------------------------------------------------------------ helpers

    private MockHttpServletResponse get(String caller, String path) {
        return getWith(TOKENS.get(caller), path);
    }

    private MockHttpServletResponse getWith(String authorization, String path) {
        var request = mvc.get().uri(path);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return request.exchange().getResponse();
    }

    private Map<String, Object> auditRow(String targetId) {
        return jdbc.queryForMap("select actor, action, outcome, correlation_id, metadata::text as metadata "
                + "from audit_event where target_id = ?", targetId);
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsString());
    }
}
