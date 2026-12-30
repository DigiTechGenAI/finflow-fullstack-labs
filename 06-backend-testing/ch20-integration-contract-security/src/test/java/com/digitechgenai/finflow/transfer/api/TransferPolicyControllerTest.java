package com.digitechgenai.finflow.transfer.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.shared.security.TestTokens;
import com.digitechgenai.finflow.shared.security.WebSliceSecurity;
import com.digitechgenai.finflow.transfer.application.TransferPolicyProperties;

@WebMvcTest(TransferPolicyController.class)
@WebSliceSecurity
@TestPropertySource(properties = {
        "finflow.transfers.max-single-amount.USD=10000.00",
        "finflow.transfers.max-single-amount.EUR=9000.00",
        "finflow.transfers.idempotency-key-retention=24h"
})
class TransferPolicyControllerTest {

    /** A slice test does not run @ConfigurationPropertiesScan, so register the record here. */
    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TransferPolicyProperties.class)
    static class PolicyConfig {
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void returnsLimitsSortedByCurrencyWithAmountsAsStrings() {
        assertThat(mvc.get().uri("/api/v1/transfer-policy")
                .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer("any-signed-in-user")))
                .hasStatus(HttpStatus.OK)
                .bodyJson().isStrictlyEqualTo("""
                        {
                          "limits": [
                            {"currency": "EUR", "maxSingleAmount": "9000.00"},
                            {"currency": "USD", "maxSingleAmount": "10000.00"}
                          ],
                          "idempotencyKeyRetention": "PT24H"
                        }
                        """);
    }
}
