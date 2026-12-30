package com.digitechgenai.finflow.cli;

import com.digitechgenai.finflow.config.DatabaseSettings;
import com.digitechgenai.finflow.persistence.Migrations;
import com.digitechgenai.finflow.testsupport.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** The packaged tool, run with java -jar as a user would: the manifest's Class-Path must find every library in lib/. */
class FinflowJarIT {

    private static final Path JAR = Path.of(System.getProperty("finflow.jar", "target/missing.jar"));

    private record Run(int exitCode, String out, String err) {
    }

    private static Run javaJar(Map<String, String> environment, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", JAR.toAbsolutePath().toString()));
        command.addAll(List.of(args));
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().remove("JAVA_TOOL_OPTIONS");
        builder.environment().remove(DatabaseSettings.PASSWORD_VARIABLE);
        builder.environment().putAll(environment);
        Process process = builder.start();
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String err = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        return new Run(process.exitValue(), out, err);
    }

    @Test
    void withoutACommandItPrintsUsageAndExitsWith64() throws Exception {
        Run run = javaJar(Map.of());

        assertThat(run.exitCode()).isEqualTo(64);
        assertThat(run.err()).startsWith("No command given.").contains("Usage: finflow <command> [arguments]");
    }

    @Test
    void withoutAPasswordItSaysWhichSettingIsMissing() throws Exception {
        Run run = javaJar(Map.of(), "reconcile");

        assertThat(run.exitCode()).isEqualTo(64);
        assertThat(run.err()).startsWith("FINFLOW_DB_PASSWORD is not set.");
    }

    @Test
    void itReconcilesARealDatabase() throws Exception {
        try (HikariDataSource dataSource = TestDatabase.dataSource(2)) {
            TestDatabase.emptySchema(dataSource);
            Migrations.migrate(dataSource, true);
        }
        DatabaseSettings settings = TestDatabase.settings();

        Run run = javaJar(Map.of("FINFLOW_DB_URL", settings.url(), "FINFLOW_DB_USER", settings.user(),
                "FINFLOW_DB_PASSWORD", settings.password()), "reconcile");

        assertThat(run.err()).isEmpty();
        assertThat(run.out().strip()).isEqualTo("Ledger reconciles.");
        assertThat(run.exitCode()).isZero();
    }
}
