package com.digitechgenai.finflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.context.ConfigurableApplicationContext;

import com.digitechgenai.finflow.FinflowApplication;
import com.digitechgenai.finflow.risk.client.RiskCheckProperties;
import com.digitechgenai.finflow.transfer.application.TransferPolicyProperties;

/**
 * Starts the real application (without a web server) to prove how profiles and secret sources combine.
 */
class ProfileConfigurationTest {

    @TempDir
    Path secrets;

    private ConfigurableApplicationContext start(String profile, String... args) {
        return new SpringApplicationBuilder(FinflowApplication.class)
                .web(WebApplicationType.NONE)
                .profiles(profile)
                .run(args);
    }

    private String secretsDirArg() {
        return "--FINFLOW_SECRETS_DIR=" + secrets.toAbsolutePath().toString().replace('\\', '/') + "/";
    }

    @Test
    void localProfileOverridesOneMapEntryAndInheritsTheOthers() {
        try (var context = start("local", secretsDirArg())) {
            var policy = context.getBean(TransferPolicyProperties.class);
            assertThat(policy.maxSingleAmount())
                    .containsEntry("USD", new BigDecimal("50000.00"))
                    .containsEntry("EUR", new BigDecimal("9000.00"));
            assertThat(context.getBean(RiskCheckProperties.class).apiKey())
                    .isEqualTo("local-dev-not-a-secret");
        }
    }

    @Test
    void prodProfileWithoutSecretsRefusesToStart() {
        assertThatThrownBy(() -> start("prod", secretsDirArg(),
                        "--finflow.risk-check.base-url=https://risk.example.invalid").close())
                .hasRootCauseInstanceOf(BindValidationException.class)
                .rootCause().hasMessageContaining("apiKey");
    }

    @Test
    void prodProfileReadsTheApiKeyFromAMountedSecretFile() throws Exception {
        var file = secrets.resolve("finflow/risk-check/api-key");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "key-from-mounted-file\n");

        try (var context = start("prod", secretsDirArg(),
                "--finflow.risk-check.base-url=https://risk.example.invalid")) {
            var risk = context.getBean(RiskCheckProperties.class);
            assertThat(risk.apiKey()).isEqualTo("key-from-mounted-file"); // trailing newline removed
            assertThat(risk.readTimeout()).hasMillis(1500);
        }
    }
}
