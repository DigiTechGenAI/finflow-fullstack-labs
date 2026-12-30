package com.digitechgenai.finflow.transfer.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.digitechgenai.finflow.account.domain.InsufficientFundsException;
import com.digitechgenai.finflow.risk.client.RiskCheckUnavailableException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.shared.security.WebSliceSecurity;
import com.digitechgenai.finflow.shared.web.CallerContext;
import com.digitechgenai.finflow.transfer.application.TransferResult;
import com.digitechgenai.finflow.transfer.application.TransferService;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferDeclinedException;

/**
 * Web-layer slice: HTTP contract, validation and error mapping. The service is mocked;
 * real persistence behaviour is covered by TransferApiIntegrationTest.
 */
@WebMvcTest(TransferController.class)
@WebSliceSecurity
class TransferControllerTest {

    private static final UUID CALLER = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID SOURCE = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID DESTINATION = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    TransferService transferService;

    /** Identity lookup is JwtCallerContext's job, tested in SecurityIntegrationTest. */
    @MockitoBean
    CallerContext callerContext;

    @BeforeEach
    void signedInAsAsha() {
        given(callerContext.currentCustomerId()).willReturn(CALLER);
    }

    private MvcTestResult post(String idempotencyKey, String body) {
        var request = mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer("asha-subject", "CUSTOMER"))
                .content(body);
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return request.exchange();
    }

    private static String body(String amount) {
        return """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":"%s","currency":"USD","reference":"Rent"}
                """.formatted(SOURCE, DESTINATION, amount);
    }

    @Test
    void createsTransferAndReturns201WithLocation() {
        Transfer transfer = Transfer.completed(CALLER, IdempotencyKey.of("key-0000001"), "f".repeat(64),
                SOURCE, DESTINATION, Money.of("250.00", "USD"), "Rent", Instant.parse("2026-12-08T10:15:30Z"));
        UUID transferId = UUID.fromString("cccccccc-0000-4000-8000-000000000001");
        ReflectionTestUtils.setField(transfer, "id", transferId);
        given(transferService.createTransfer(any())).willReturn(new TransferResult(transfer, false));

        MvcTestResult result = post("key-0000001", body("250.00"));

        assertThat(result).hasStatus(HttpStatus.CREATED)
                .hasHeader("Location", "http://localhost/api/v1/transfers/" + transferId)
                .hasHeader("Idempotent-Replayed", "false");
        assertThat(result).bodyJson().extractingPath("$.amount").isEqualTo("250.00");
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
    }

    @Test
    void invalidBodyReturns400ProblemWithFieldErrors() {
        MvcTestResult result = post("key-0000001", body("12.3.4"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/validation-error");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("amount");
        verify(transferService, never()).createTransfer(any());
    }

    @Test
    void missingIdempotencyKeyReturns400() {
        MvcTestResult result = post(null, body("250.00"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        verify(transferService, never()).createTransfer(any());
    }

    @Test
    void malformedIdempotencyKeyReturns400() {
        MvcTestResult result = post("bad key!", body("250.00"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/invalid-idempotency-key");
    }

    @Test
    void tooManyDecimalPlacesForTheCurrencyReturns400() {
        MvcTestResult result = post("key-0000001", body("10.005"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/invalid-amount");
    }

    @Test
    void businessRuleViolationReturns422Problem() {
        given(transferService.createTransfer(any())).willThrow(new InsufficientFundsException(SOURCE));

        MvcTestResult result = post("key-0000001", body("999999.00"));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/insufficient-funds");
        assertThat(result).bodyJson().extractingPath("$.instance").isEqualTo("/api/v1/transfers");
    }

    @Test
    void missingTokenReturns401WithoutReachingTheService() {
        MvcTestResult result = mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "key-0000001")
                .content(body("250.00"))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/authentication-required");
        verify(transferService, never()).createTransfer(any());
    }

    @Test
    void riskCheckDeclineReturns422WithoutRevealingTheReason() throws Exception {
        given(transferService.createTransfer(any())).willThrow(new TransferDeclinedException("velocity-rule-7"));

        MvcTestResult result = post("key-0000001", body("250.00"));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/transfer-declined");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("The transfer was declined.");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("velocity-rule-7");
    }

    @Test
    void unavailableRiskCheckReturns503WithRetryAfter() {
        given(transferService.createTransfer(any()))
                .willThrow(new RiskCheckUnavailableException("The risk check did not answer", null));

        MvcTestResult result = post("key-0000001", body("250.00"));

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .hasHeader(HttpHeaders.RETRY_AFTER, "5");
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/risk-check-unavailable");
    }

    // Chapter 20: found by the coverage report. Both handlers existed, and no test had ever reached them.

    @Test
    void lockConflictReturns409AndAsksForARetryWithTheSameKey() {
        given(transferService.createTransfer(any()))
                .willThrow(new CannotAcquireLockException("could not obtain lock on row in relation \"account\""));

        MvcTestResult result = post("key-0000001", body("250.00"));

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/concurrent-update");
        assertThat(result).bodyText().contains("same Idempotency-Key").doesNotContain("relation");
    }

    @Test
    void anUnexpectedFailureReturns500WithoutLeakingTheCause() {
        given(transferService.createTransfer(any()))
                .willThrow(new IllegalStateException("connection to db-primary.internal:5432 refused"));

        MvcTestResult result = post("key-0000001", body("250.00"));

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/internal-error");
        assertThat(result).bodyText().doesNotContain("db-primary", "IllegalStateException", "5432");
    }
}
