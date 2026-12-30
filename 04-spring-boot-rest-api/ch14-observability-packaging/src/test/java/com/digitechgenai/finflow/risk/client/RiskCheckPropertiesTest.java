package com.digitechgenai.finflow.risk.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class RiskCheckPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(RiskCheckProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class);

    @Test
    void appliesDefaultTimeouts() {
        runner.withPropertyValues(
                        "finflow.risk-check.base-url=http://localhost:8089",
                        "finflow.risk-check.api-key=k")
                .run(context -> {
                    var props = context.getBean(RiskCheckProperties.class);
                    assertThat(props.baseUrl()).isEqualTo(URI.create("http://localhost:8089"));
                    assertThat(props.connectTimeout()).isEqualTo(Duration.ofSeconds(1));
                    assertThat(props.readTimeout()).isEqualTo(Duration.ofSeconds(2));
                });
    }

    @Test
    void aDurationWithoutAUnitIsReadAsMilliseconds() {
        runner.withPropertyValues(
                        "finflow.risk-check.base-url=http://localhost:8089",
                        "finflow.risk-check.api-key=k",
                        "finflow.risk-check.read-timeout=1500")
                .run(context -> assertThat(context.getBean(RiskCheckProperties.class).readTimeout())
                        .isEqualTo(Duration.ofMillis(1500)));
    }

    @Test
    void refusesToStartWithoutAnApiKey() {
        runner.withPropertyValues("finflow.risk-check.base-url=http://localhost:8089")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .hasMessageContaining("apiKey")
                        .hasMessageContaining("must not be blank"));
    }

    @Test
    void refusesABlankApiKey() {
        runner.withPropertyValues(
                        "finflow.risk-check.base-url=http://localhost:8089",
                        "finflow.risk-check.api-key=   ")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void refusesToStartWithoutABaseUrl() {
        runner.withPropertyValues("finflow.risk-check.api-key=k")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .hasMessageContaining("baseUrl")
                        .hasMessageContaining("must not be null"));
    }

    @Test
    void bindsFromTheDocumentedEnvironmentVariableNames() {
        runner.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                                Map.of("FINFLOW_RISKCHECK_BASEURL", "https://risk.example.invalid",
                                        "FINFLOW_RISKCHECK_APIKEY", "from-env"))))
                .run(context -> {
                    var props = context.getBean(RiskCheckProperties.class);
                    assertThat(props.baseUrl()).hasHost("risk.example.invalid");
                    assertThat(props.apiKey()).isEqualTo("from-env");
                });
    }

    @Test
    void toStringNeverContainsTheSecret() {
        var props = new RiskCheckProperties(URI.create("http://x"), Duration.ofSeconds(1),
                Duration.ofSeconds(2), "s3cr3t-value");

        assertThat(props.toString()).doesNotContain("s3cr3t-value").contains("apiKey=******");
    }
}
