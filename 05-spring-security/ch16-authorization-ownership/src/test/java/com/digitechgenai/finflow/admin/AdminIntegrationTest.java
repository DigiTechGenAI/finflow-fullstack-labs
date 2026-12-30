package com.digitechgenai.finflow.admin;

import static com.digitechgenai.finflow.FinflowTestData.ADAM_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_SUBJECT;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static com.digitechgenai.finflow.FinflowTestData.balanceOf;
import static com.digitechgenai.finflow.FinflowTestData.bearerFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.application.AccountAdministration;
import com.digitechgenai.finflow.account.domain.FreezeReason;
import com.digitechgenai.finflow.risk.client.RiskCheckStub;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.shared.security.TestTokens;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Administrative actions and the audit trail that records them. */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@AutoConfigureMetrics
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class AdminIntegrationTest {

    private static final String PROBLEMS = "https://finflow.example/problems/";
    private static final String ADAM = TestTokens.bearer(ADAM_SUBJECT, "ADMIN");

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    RiskCheckStub riskCheck;

    @Autowired
    AccountAdministration administration;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
        riskCheck.reset();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------ freeze

    @Test
    void aFreezeIsAuditedAndStopsTransfers() throws Exception {
        MockHttpServletResponse response = freeze(ASHA_USD, "SUSPECTED_FRAUD", "CASE-1042");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(body(response).get("status").asString()).isEqualTo("FROZEN");
        Map<String, Object> audit = jdbc.queryForMap(
                "select actor, action, outcome, metadata::text as metadata from audit_event where target_id = ?",
                ASHA_USD.toString());
        assertThat(audit).containsEntry("actor", ADAM_SUBJECT).containsEntry("action", "ACCOUNT_FROZEN")
                .containsEntry("outcome", "SUCCEEDED");
        assertThat(audit.get("metadata").toString())
                .contains("\"reasonCode\": \"SUSPECTED_FRAUD\"", "\"caseReference\": \"CASE-1042\"");

        MockHttpServletResponse transfer = transfer(ASHA_USD, BEN_USD);
        assertThat(transfer.getStatus()).isEqualTo(422);
        assertThat(body(transfer).get("type").asString()).isEqualTo(PROBLEMS + "account-not-active");
        assertThat(balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("100.00");
    }

    @Test
    void freezingTwiceChangesNothingTheSecondTime() {
        freeze(ASHA_USD, "CUSTOMER_REQUEST", "CASE-7");
        MockHttpServletResponse again = freeze(ASHA_USD, "CUSTOMER_REQUEST", "CASE-7");

        assertThat(again.getStatus()).isEqualTo(200);
        assertThat(jdbc.queryForList("select outcome from audit_event where target_id = ? order by occurred_at",
                String.class, ASHA_USD.toString())).containsExactly("SUCCEEDED", "NO_CHANGE");
    }

    @Test
    void aFreezeNeedsAReasonCodeAndACaseReference() {
        assertThat(freeze(ASHA_USD, "BECAUSE_I_SAID_SO", "CASE-1").getStatus()).isEqualTo(400);
        assertThat(freeze(ASHA_USD, "SUSPECTED_FRAUD", "call Asha on 555-0100").getStatus()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select status from account where id = ?", String.class, ASHA_USD))
                .isEqualTo("ACTIVE");
    }

    @Test
    void freezingAMissingOrClosedAccountIsRefused() throws Exception {
        assertThat(freeze(UUID.fromString("99999999-9999-4999-8999-999999999999"), "LEGAL_ORDER", "LGL-1")
                .getStatus()).isEqualTo(404);

        UUID closed = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000009");
        FinflowTestData.insertAccount(jdbc, closed, ASHA, "FF00ASHA0009", "USD", "0.00", "CLOSED");
        MockHttpServletResponse response = freeze(closed, "LEGAL_ORDER", "LGL-1");
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(body(response).get("type").asString()).isEqualTo(PROBLEMS + "account-closed");
    }

    @Test
    void onlyAnAdminMayFreezeEvenWhenTheWebLayerIsBypassed() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(ASHA_SUBJECT, null, "ROLE_CUSTOMER"));

        assertThatThrownBy(() -> administration.freeze(ASHA_USD, FreezeReason.SUSPECTED_FRAUD, "CASE-1"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(jdbc.queryForObject("select status from account where id = ?", String.class, ASHA_USD))
                .isEqualTo("ACTIVE");
    }

    // ------------------------------------------------------------------ transfers are audited too

    @Test
    void aCompletedTransferIsAuditedAndARefusedOneIsNot() throws Exception {
        MockHttpServletResponse done = transfer(ASHA_USD, BEN_USD);
        String transferId = body(done).get("id").asString();

        Map<String, Object> audit = jdbc.queryForMap(
                "select actor, action, outcome, metadata::text as metadata from audit_event where target_id = ?",
                transferId);
        assertThat(audit).containsEntry("actor", ASHA_SUBJECT).containsEntry("action", "TRANSFER_COMPLETED");
        assertThat(audit.get("metadata").toString()).contains("\"amount\": \"10.00\"", "\"currency\": \"USD\"");

        // Ben's account as the source: refused (404), audited as a denial, no TRANSFER_COMPLETED.
        assertThat(transfer(BEN_USD, ASHA_USD).getStatus()).isEqualTo(404);
        assertThat(jdbc.queryForList("select action || ':' || outcome from audit_event order by occurred_at",
                String.class)).containsExactly("TRANSFER_COMPLETED:SUCCEEDED", "TRANSFER_REQUESTED:DENIED");
    }

    // ------------------------------------------------------------------ the audit trail

    @Test
    void auditSearchFiltersPagesAndIsItselfAudited() throws Exception {
        freeze(ASHA_USD, "CUSTOMER_REQUEST", "CASE-1");
        freeze(ASHA_USD, "CUSTOMER_REQUEST", "CASE-2");
        freeze(BEN_USD, "CUSTOMER_REQUEST", "CASE-3");

        JsonNode first = body(search("?targetId=" + ASHA_USD + "&size=1"));
        assertThat(first.get("items")).hasSize(1);
        assertThat(first.get("items").get(0).get("outcome").asString()).isEqualTo("NO_CHANGE");
        assertThat(first.get("items").get(0).get("metadata").get("caseReference").asString()).isEqualTo("CASE-2");

        JsonNode second = body(search("?targetId=" + ASHA_USD + "&size=1&cursor=" + first.get("nextCursor").asString()));
        assertThat(second.get("items").get(0).get("outcome").asString()).isEqualTo("SUCCEEDED");
        assertThat(second.get("nextCursor").isNull()).isTrue();

        assertThat(jdbc.queryForObject("select count(*) from audit_event where action = 'AUDIT_SEARCHED'",
                Integer.class)).isEqualTo(2);
    }

    @Test
    void theAuditTrailIsAppendOnly() {
        freeze(ASHA_USD, "CUSTOMER_REQUEST", "CASE-1");

        assertThatThrownBy(() -> jdbc.update("update audit_event set outcome = 'DENIED'"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from audit_event"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThat(jdbc.queryForList("select outcome from audit_event", String.class)).containsExactly("SUCCEEDED");
    }

    // ------------------------------------------------------------------ helpers

    private MockHttpServletResponse freeze(UUID accountId, String reasonCode, String caseReference) {
        return mvc.post().uri("/api/v1/admin/accounts/{id}/freeze", accountId)
                .header(HttpHeaders.AUTHORIZATION, ADAM)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reasonCode":"%s","caseReference":"%s"}""".formatted(reasonCode, caseReference))
                .exchange().getResponse();
    }

    private MockHttpServletResponse search(String query) {
        return mvc.get().uri("/api/v1/admin/audit-events" + query).header(HttpHeaders.AUTHORIZATION, ADAM)
                .exchange().getResponse();
    }

    private MockHttpServletResponse transfer(UUID source, UUID destination) {
        return mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, bearerFor(ASHA))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"10.00","currency":"USD"}
                        """.formatted(source, destination))
                .exchange().getResponse();
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsString());
    }
}
