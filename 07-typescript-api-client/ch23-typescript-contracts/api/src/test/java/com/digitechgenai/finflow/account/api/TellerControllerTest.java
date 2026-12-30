package com.digitechgenai.finflow.account.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.shared.security.WebSliceSecurity;

/** Chapter 19: the teller lookup. Only the URL rule and the mapping are tested here. */
@WebMvcTest(TellerController.class)
@WebSliceSecurity
class TellerControllerTest {

    private static final UUID BEN = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");
    private static final String URI = "/api/v1/teller/customers/" + BEN + "/accounts";

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    AccountQueries queries;

    @Test
    void aTellerSeesTheCustomersAccounts() {
        given(queries.accountsForTeller(BEN)).willReturn(List.of(
                new Account(BEN_USD, BEN, "FF00BEN00001", Money.of("80.00", "USD"), AccountStatus.FROZEN)));

        MvcTestResult result = mvc.get().uri(URI)
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer("tina-subject", "TELLER")).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                [{"id":"bbbbbbbb-0000-4000-8000-000000000001","accountNumber":"FF00BEN00001",
                  "currency":"USD","status":"FROZEN","balance":"80.00"}]""");
    }

    @ParameterizedTest(name = "{0} -> 403")
    @ValueSource(strings = { "CUSTOMER", "ADMIN" })
    void onlyTellersMayUseIt(String role) {
        MvcTestResult result = mvc.get().uri(URI)
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer("someone", role)).exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        verifyNoInteractions(queries);
    }

    @Test
    void noTokenIs401() {
        assertThat(mvc.get().uri(URI).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(queries);
    }
}
