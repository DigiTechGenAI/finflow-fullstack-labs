package com.digitechgenai.finflow.account.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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

import com.digitechgenai.finflow.account.application.AccountQueries;
import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.ledger.application.AccountTransaction;
import com.digitechgenai.finflow.ledger.application.HistoryPage;
import com.digitechgenai.finflow.ledger.application.InvalidHistoryCursorException;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.shared.security.WebSliceSecurity;
import com.digitechgenai.finflow.shared.web.CallerContext;

/**
 * Chapter 19: the account endpoints as HTTP, without the database. The real security rules and token
 * validation run (WebSliceSecurity); AccountQueries is a mock, because the access policy behind it
 * has its own tests (Chapter 18) and so do the queries (integration tests).
 */
@WebMvcTest(AccountController.class)
@WebSliceSecurity
class AccountControllerTest {

    private static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    private static final String CUSTOMER = TestTokens.bearer("asha-subject", "CUSTOMER");
    private static final String TELLER = TestTokens.bearer("tina-subject", "TELLER");
    private static final String ADMIN = TestTokens.bearer("adam-subject", "ADMIN");

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    AccountQueries queries;

    @MockitoBean
    CallerContext callers;

    private MvcTestResult get(String uri, String token) {
        var request = mvc.get().uri(uri);
        return (token == null ? request : request.header(HttpHeaders.AUTHORIZATION, token)).exchange();
    }

    private static Account ashaUsd() {
        return new Account(ASHA_USD, ASHA, "FF00ASHA0001", Money.of("1250.50", "USD"), AccountStatus.ACTIVE);
    }

    @Test
    void aCustomerGetsTheirAccountsAsDtosWithMoneyAsStrings() {
        given(callers.currentCustomerId()).willReturn(ASHA);
        given(queries.accountsOf(ASHA)).willReturn(List.of(ashaUsd()));

        MvcTestResult result = get("/api/v1/accounts", CUSTOMER);

        assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                [{"id":"aaaaaaaa-0000-4000-8000-000000000001","accountNumber":"FF00ASHA0001",
                  "currency":"USD","status":"ACTIVE","balance":"1250.50"}]""");
        // Entity internals never reach the client.
        assertThat(result).bodyJson().doesNotHavePath("$[0].version");
        assertThat(result).bodyJson().doesNotHavePath("$[0].customerId");
    }

    @ParameterizedTest(name = "{0} on {1} -> {2}")
    @CsvSource({
            "TELLER, /api/v1/accounts,                                                 403",
            "ADMIN,  /api/v1/accounts,                                                 403",
            "ADMIN,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              403",
            "ADMIN,  /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001/transactions, 403",
            "NONE,   /api/v1/accounts,                                                 401",
            "NONE,   /api/v1/accounts/aaaaaaaa-0000-4000-8000-000000000001,              401",
    })
    void theUrlRulesRefuseTheWrongRoleBeforeTheQueriesRun(String role, String uri, int status) {
        String token = switch (role) {
            case "TELLER" -> TELLER;
            case "ADMIN" -> ADMIN;
            default -> null;
        };

        MvcTestResult result = get(uri, token);

        assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        verifyNoInteractions(queries);
    }

    @Test
    void someoneElsesAccountIsNotFound() {
        given(queries.account(BEN_USD)).willThrow(new AccountNotFoundException(BEN_USD));

        MvcTestResult result = get("/api/v1/accounts/" + BEN_USD, CUSTOMER);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/account-not-found");
    }

    @Test
    void aMalformedAccountIdIsABadRequest() {
        MvcTestResult result = get("/api/v1/accounts/not-a-uuid", CUSTOMER);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        // Chapter 19 fix: the same shape as an invalid body, and the value sent is not echoed back.
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"type":"https://finflow.example/problems/validation-error",
                 "errors":[{"field":"accountId","message":"must be a UUID"}]}""");
        assertThat(result).bodyJson().extractingPath("$.detail").asString().doesNotContain("not-a-uuid");
        verifyNoInteractions(queries);
    }

    @Test
    void historyIsServedAsStringsAndUtcTimestamps() {
        UUID entry = UUID.fromString("eeeeeeee-0000-4000-8000-000000000001");
        UUID transfer = UUID.fromString("cccccccc-0000-4000-8000-000000000001");
        given(queries.history(ASHA_USD, null, 20)).willReturn(new HistoryPage(List.of(new AccountTransaction(entry,
                transfer, EntryDirection.DEBIT, new BigDecimal("25.0000"), "USD",
                Instant.parse("2026-12-15T09:00:00.123456Z"), BEN_USD)), "next-page-cursor"));

        MvcTestResult result = get("/api/v1/accounts/" + ASHA_USD + "/transactions", CUSTOMER);

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"items":[{"entryId":"eeeeeeee-0000-4000-8000-000000000001",
                           "transferId":"cccccccc-0000-4000-8000-000000000001",
                           "direction":"DEBIT","amount":"25.00","currency":"USD",
                           "createdAt":"2026-12-15T09:00:00.123456Z",
                           "counterpartyAccountId":"bbbbbbbb-0000-4000-8000-000000000001"}],
                 "nextCursor":"next-page-cursor"}""");
    }

    @Test
    void historyPassesTheCursorAndSizeThrough() {
        given(queries.history(ASHA_USD, "abc", 5)).willReturn(new HistoryPage(List.of(), null));

        assertThat(get("/api/v1/accounts/" + ASHA_USD + "/transactions?cursor=abc&size=5", TELLER)).hasStatusOk();

        verify(queries).history(ASHA_USD, "abc", 5);
    }

    @ParameterizedTest(name = "size={0} -> 400: {1}")
    @CsvSource({
            "0,      must be greater than or equal to 1",
            "-1,     must be greater than or equal to 1",
            "101,    must be less than or equal to 100",
            "twenty, must be a whole number",
    })
    void aPageSizeOutsideOneToOneHundredIsRefusedBeforeTheQuery(String size, String message) {
        MvcTestResult result = get("/api/v1/accounts/" + ASHA_USD + "/transactions?size=" + size, CUSTOMER);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo("https://finflow.example/problems/validation-error");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("size");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").isEqualTo(message);
        verify(queries, org.mockito.Mockito.never()).history(any(), any(), anyInt());
    }

    @Test
    void aCursorTheServerDidNotIssueIsABadRequest() {
        given(queries.history(ASHA_USD, "forged", 20)).willThrow(new InvalidHistoryCursorException());

        MvcTestResult result = get("/api/v1/accounts/" + ASHA_USD + "/transactions?cursor=forged", CUSTOMER);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo("https://finflow.example/problems/invalid-cursor");
    }
}
