package com.digitechgenai.finflow.contract;

import static com.digitechgenai.finflow.shared.security.TestTokens.bearer;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.PostgresTestcontainersConfig;

/**
 * Chapter 23. With the default configuration (as in production) the document is not served: its path has no
 * security rule, so the API chain's deny-by-default answers, whoever asks.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
@ActiveProfiles("test")
class OpenApiDocumentDisabledIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void anonymousCallersGet401() {
        assertThat(mvc.get().uri("/v3/api-docs").exchange()).hasStatus(401);
    }

    @Test
    void evenAnAdministratorGetsNoDocument() {
        var response = mvc.get().uri("/v3/api-docs").header("Authorization", bearer("admin-subject", "ADMIN")).exchange();
        assertThat(response.getResponse().getStatus()).isEqualTo(403);
        assertThat(response.getResponse().getContentType()).isEqualTo("application/problem+json");
    }
}
