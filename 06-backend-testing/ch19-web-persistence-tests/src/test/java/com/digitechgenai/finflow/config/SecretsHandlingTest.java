package com.digitechgenai.finflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;

import com.digitechgenai.finflow.risk.client.RiskCheckProperties;

/**
 * Chapter 17: secrets reach the application from outside the repository, and the files that are
 * committed contain none.
 */
class SecretsHandlingTest {

    /** Keys whose values are credentials, wherever they appear in a YAML file. */
    private static final Pattern SECRET_LINE = Pattern.compile(
            "^\\s*([\\w-]*(password|secret|api-key|apikey|token)[\\w-]*):\\s*(.*)$", Pattern.CASE_INSENSITIVE);
    /** The only acceptable value: an environment placeholder with an empty default. */
    private static final Pattern EMPTY_PLACEHOLDER = Pattern.compile("^\\$\\{[A-Z0-9_]+:?}(\\s*#.*)?$");

    @ParameterizedTest
    @ValueSource(strings = { "application.yaml", "application-prod.yaml" })
    void sharedConfigurationFilesContainNoCredentials(String file) throws IOException {
        List<String> lines = Files.readAllLines(Path.of("src/main/resources", file));

        for (String line : lines) {
            Matcher secret = SECRET_LINE.matcher(line);
            if (secret.matches() && !secret.group(3).isBlank()) {
                assertThat(secret.group(3).trim())
                        .as("%s: %s", file, secret.group(1))
                        .matches(EMPTY_PLACEHOLDER);
            }
        }
    }

    @Test
    void aMountedSecretFileIsReadThroughTheApplicationsOwnImport(@TempDir Path secrets) throws IOException {
        // The layout Docker and Kubernetes use: one file per property, the path spelling the property name.
        Path apiKey = secrets.resolve("finflow/risk-check/api-key");
        Files.createDirectories(apiKey.getParent());
        Files.writeString(apiKey, "from-a-mounted-file\n");          // editors and `echo` add a newline

        try (ConfigurableApplicationContext context = start("--FINFLOW_SECRETS_DIR=" + secrets.toAbsolutePath() + "/")) {
            // Read through application.yaml's spring.config.import, with the trailing newline removed.
            assertThat(context.getBean(RiskCheckProperties.class).apiKey()).isEqualTo("from-a-mounted-file");
        }
    }

    @Test
    void withoutTheSecretTheApplicationDoesNotStart(@TempDir Path emptySecrets) {
        assertThatThrownBy(() -> start("--FINFLOW_SECRETS_DIR=" + emptySecrets.toAbsolutePath() + "/").close())
                .hasStackTraceContaining("Binding validation errors on finflow.risk-check")
                .hasStackTraceContaining("apiKey");
    }

    /** Only the configuration-properties machinery: no database, no web server, no Keycloak. */
    private static ConfigurableApplicationContext start(String... args) {
        return new SpringApplicationBuilder(Probe.class)
                .web(WebApplicationType.NONE)
                .properties("finflow.risk-check.base-url=http://risk-check.test.invalid")
                .run(args);
    }

    @EnableConfigurationProperties(RiskCheckProperties.class)
    static class Probe {
    }
}
