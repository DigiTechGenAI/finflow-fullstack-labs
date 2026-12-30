package com.digitechgenai.finflow.risk.client;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Imported by every integration test next to PostgresTestcontainersConfig: one stub per test
 * context, and finflow.risk-check.base-url pointed at it before the application starts.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RiskCheckStubConfig {

    @Bean(destroyMethod = "close")
    RiskCheckStub riskCheckStub() {
        return new RiskCheckStub();
    }

    @Bean
    DynamicPropertyRegistrar riskCheckStubProperties(RiskCheckStub stub) {
        return registry -> registry.add("finflow.risk-check.base-url", () -> stub.baseUrl().toString());
    }
}
