package com.digitechgenai.finflow.admin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.digitechgenai.finflow.account.application.AccountAdministration;
import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.account.domain.FreezeReason;
import com.digitechgenai.finflow.audit.application.AuditEvent;
import com.digitechgenai.finflow.audit.application.AuditPage;
import com.digitechgenai.finflow.audit.application.AuditQueries;
import com.digitechgenai.finflow.audit.application.AuditSearch;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.shared.security.WebSliceSecurity;

/**
 * Chapter 19: the admin endpoints. The URL rule is tested here; the @PreAuthorize on
 * AccountAdministration is not, because the service is a mock (Chapter 18 and the integration tests
 * cover that second layer).
 */
@WebMvcTest(AdminController.class)
@WebSliceSecurity
class AdminControllerTest {

    private static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final String FREEZE = "/api/v1/admin/accounts/" + ASHA_USD + "/freeze";
    private static final String ADMIN = TestTokens.bearer("adam-subject", "ADMIN");

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    AccountAdministration administration;

    @MockitoBean
    AuditQueries auditQueries;

    private MvcTestResult freeze(String token, String body) {
        return mvc.post().uri(FREEZE).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    @Test
    void anAdminFreezesAnAccount() {
        given(administration.freeze(ASHA_USD, FreezeReason.SUSPECTED_FRAUD, "CASE-1042")).willReturn(
                new Account(ASHA_USD, ASHA, "FF00ASHA0001", Money.of("1250.50", "USD"), AccountStatus.FROZEN));

        MvcTestResult result = freeze(ADMIN, """
                {"reasonCode":"SUSPECTED_FRAUD","caseReference":"CASE-1042"}""");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("FROZEN");
        assertThat(result).bodyJson().extractingPath("$.balance").isEqualTo("1250.50");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            missing reason       | {"caseReference":"CASE-1042"}                          | reasonCode    | must not be null
            free-text case ref   | {"reasonCode":"LEGAL_ORDER","caseReference":"Asha D."} | caseReference | must look like CASE-1042
            missing case ref     | {"reasonCode":"LEGAL_ORDER"}                           | caseReference | must not be null
            """)
    void anInvalidFreezeRequestIsRefusedWithTheFieldNamed(String name, String body, String field, String message) {
        MvcTestResult result = freeze(ADMIN, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo(field);
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").isEqualTo(message);
        verifyNoInteractions(administration);
    }

    @Test
    void aReasonCodeOutsideTheListIsABadRequest() {
        MvcTestResult result = freeze(ADMIN, """
                {"reasonCode":"BECAUSE_I_SAID_SO","caseReference":"CASE-1042"}""");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        verifyNoInteractions(administration);
    }

    @Test
    void freezingAnUnknownAccountIs404() {
        given(administration.freeze(ASHA_USD, FreezeReason.LEGAL_ORDER, "CASE-7"))
                .willThrow(new AccountNotFoundException(ASHA_USD));

        assertThat(freeze(ADMIN, """
                {"reasonCode":"LEGAL_ORDER","caseReference":"CASE-7"}""")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @ParameterizedTest(name = "{0} -> 403")
    @CsvSource({ "CUSTOMER", "TELLER" })
    void onlyAdminsReachTheAdminEndpoints(String role) {
        String token = TestTokens.bearer("someone", role);

        assertThat(freeze(token, """
                {"reasonCode":"LEGAL_ORDER","caseReference":"CASE-7"}""")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri("/api/v1/admin/audit-events").header(HttpHeaders.AUTHORIZATION, token).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        verifyNoInteractions(administration, auditQueries);
    }

    @Test
    void auditSearchBindsTheFiltersAndReturnsUtcTimestamps() {
        AuditSearch expected = new AuditSearch("adam-subject", ASHA_USD.toString(),
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-15T00:00:00Z"));
        given(auditQueries.search(expected, null, 10)).willReturn(new AuditPage(List.of(new AuditEvent(
                UUID.fromString("dddddddd-0000-4000-8000-000000000001"), Instant.parse("2026-12-14T16:30:00Z"),
                "adam-subject", "ACCOUNT_FROZEN", "ACCOUNT", ASHA_USD.toString(), "SUCCEEDED",
                "corr-1", Map.of("reasonCode", "LEGAL_ORDER"))), null));

        MvcTestResult result = mvc.get().uri("/api/v1/admin/audit-events?actor={a}&targetId={t}&from={f}&to={to}&size=10",
                        "adam-subject", ASHA_USD, "2026-12-01T00:00:00Z", "2026-12-15T00:00:00Z")
                .header(HttpHeaders.AUTHORIZATION, ADMIN).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.items[0].occurredAt").isEqualTo("2026-12-14T16:30:00Z");
        assertThat(result).bodyJson().extractingPath("$.items[0].metadata.reasonCode").isEqualTo("LEGAL_ORDER");
        verify(auditQueries).search(expected, null, 10);
    }

    @Test
    void aTimestampThatIsNotAnInstantIsABadRequest() {
        MvcTestResult result = mvc.get().uri("/api/v1/admin/audit-events?from=15/12/2026")
                .header(HttpHeaders.AUTHORIZATION, ADMIN).exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("from");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message")
                .isEqualTo("must be an ISO-8601 instant such as 2026-12-15T09:00:00Z");
        verify(auditQueries, never()).search(any(), any(), anyInt());
    }
}
