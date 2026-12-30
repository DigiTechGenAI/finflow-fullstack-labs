package com.digitechgenai.finflow.transfer.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class TransferPolicyPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TransferPolicyProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class);

    @Test
    void bindsLimitsAndAppliesDefaultRetention() {
        runner.withPropertyValues(
                        "finflow.transfers.max-single-amount.USD=10000.00",
                        "finflow.transfers.max-single-amount.EUR=9000.00")
                .run(context -> {
                    var policy = context.getBean(TransferPolicyProperties.class);
                    assertThat(policy.maxSingleAmount())
                            .containsExactly(
                                    Map.entry("EUR", new BigDecimal("9000.00")),
                                    Map.entry("USD", new BigDecimal("10000.00")));
                    assertThat(policy.idempotencyKeyRetention()).isEqualTo(Duration.ofHours(24));
                });
    }

    @Test
    void readsDurationsInSpringBootFormat() {
        runner.withPropertyValues(
                        "finflow.transfers.max-single-amount.USD=1.00",
                        "finflow.transfers.idempotency-key-retention=7d")
                .run(context -> assertThat(context.getBean(TransferPolicyProperties.class)
                        .idempotencyKeyRetention()).isEqualTo(Duration.ofDays(7)));
    }

    @Test
    void environmentVariableKeysArriveInLowerCaseAndAreNormalised() {
        runner.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                                Map.of("FINFLOW_TRANSFERS_MAXSINGLEAMOUNT_USD", "750000.00"))))
                .run(context -> assertThat(context.getBean(TransferPolicyProperties.class)
                        .maxSingleAmount()).containsEntry("USD", new BigDecimal("750000.00")));
    }

    @Test
    void learningTest_rawMapBindingFromEnvironmentVariableUsesLowerCaseKey() {
        var environment = new StandardEnvironment();
        environment.getPropertySources().replace(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        Map.of("FINFLOW_TRANSFERS_MAXSINGLEAMOUNT_USD", "750000.00")));
        ConfigurationPropertySources.attach(environment);

        Map<String, String> raw = Binder.get(environment)
                .bind("finflow.transfers.max-single-amount", Bindable.mapOf(String.class, String.class))
                .get();

        assertThat(raw).containsOnlyKeys("usd");
    }

    @Test
    void rejectsMoreThanTwoDecimalPlaces() {
        runner.withPropertyValues("finflow.transfers.max-single-amount.USD=100.005")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .hasMessageContaining("maxSingleAmount[USD]")
                        .hasMessageContaining("numeric value out of bounds"));
    }

    @Test
    void rejectsZeroAmount() {
        runner.withPropertyValues("finflow.transfers.max-single-amount.EUR=0")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .hasMessageContaining("maxSingleAmount[EUR]")
                        .hasMessageContaining("must be greater than 0"));
    }

    @Test
    void rejectsSomethingThatIsNotACurrencyCode() {
        runner.withPropertyValues("finflow.transfers.max-single-amount.DOLLARS=100.00")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .hasMessageContaining("must be an ISO 4217 code such as USD"));
    }

    @Test
    void rejectsAPolicyWithNoLimits() {
        runner.run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause()
                .hasMessageContaining("maxSingleAmount")
                .hasMessageContaining("must not be empty"));
    }

    @Test
    void looksUpALimitByCurrencyCode() {
        runner.withPropertyValues("finflow.transfers.max-single-amount.USD=10000.00")
                .run(context -> {
                    var policy = context.getBean(TransferPolicyProperties.class);
                    assertThat(policy.maxSingleAmountFor("USD")).contains(new BigDecimal("10000.00"));
                    assertThat(policy.maxSingleAmountFor("GBP")).isEmpty();
                });
    }

    @Test
    void theBoundMapCannotBeModifiedAtRuntime() {
        runner.withPropertyValues("finflow.transfers.max-single-amount.USD=1.00")
                .run(context -> {
                    var limits = context.getBean(TransferPolicyProperties.class).maxSingleAmount();
                    org.assertj.core.api.Assertions
                            .assertThatThrownBy(() -> limits.put("USD", BigDecimal.TEN))
                            .isInstanceOf(UnsupportedOperationException.class);
                });
    }
}
