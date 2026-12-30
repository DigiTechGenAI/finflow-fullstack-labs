package com.digitechgenai.finflow.shared.security;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_SUBJECT;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;

/**
 * The identity provider's key endpoint is unreachable, as when Keycloak is down while the API
 * starts. A well-formed token cannot be checked: that is FinFlow's problem, not the client's.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:1/certs")
class SigningKeysUnavailableIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void aTokenThatCannotBeCheckedGets503NotA500() throws Exception {
        MockHttpServletResponse response = mvc.get().uri("/api/v1/transfer-policy")
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer(ASHA_SUBJECT, "CUSTOMER"))
                .exchange().getResponse();

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
        assertThat(response.getContentAsString()).contains("/problems/authentication-unavailable");
    }

    @Test
    void aMissingTokenIsStillTheClientsProblem() {
        assertThat(mvc.get().uri("/api/v1/transfer-policy")).hasStatus(401);
    }
}
