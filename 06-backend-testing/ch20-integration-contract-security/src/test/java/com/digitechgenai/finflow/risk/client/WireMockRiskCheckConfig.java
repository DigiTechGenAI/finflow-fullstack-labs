package com.digitechgenai.finflow.risk.client;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Use instead of {@link RiskCheckStubConfig} when a test needs the real simulator: one WireMock
 * container per test context (Spring Boot starts container beans), and finflow.risk-check.base-url
 * pointed at it before the application starts.
 */
@TestConfiguration(proxyBeanMethods = false)
public class WireMockRiskCheckConfig {

    @Bean
    WireMockRiskCheck wireMockRiskCheck() {
        return new WireMockRiskCheck();
    }

    @Bean
    DynamicPropertyRegistrar wireMockRiskCheckProperties(WireMockRiskCheck wireMock) {
        return registry -> registry.add("finflow.risk-check.base-url", () -> wireMock.baseUrl().toString());
    }
}
