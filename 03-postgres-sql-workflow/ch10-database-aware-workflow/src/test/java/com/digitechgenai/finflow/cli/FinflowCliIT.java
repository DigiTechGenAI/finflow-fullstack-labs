package com.digitechgenai.finflow.cli;

import com.digitechgenai.finflow.config.DatabaseSettings;
import com.digitechgenai.finflow.testsupport.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The finflow tool, called in-process against a real PostgreSQL: what it prints and the exit code it returns. */
class FinflowCliIT {

    private static final String TRANSFER_ID = "0e4c3a51-6f2b-4d7a-9c1e-2b8f5d3a7e10";
    private static HikariDataSource dataSource;

    private record Result(int exitCode, String out, String err) {

        /** The expected text is written with \n; println writes the platform's line separator. */
        Result normalized() {
            return new Result(exitCode, out.replace("\n", System.lineSeparator()), err.replace("\n", System.lineSeparator()));
        }
    }

    @BeforeAll
    static void connect() {
        dataSource = TestDatabase.dataSource(2);
    }

    @AfterAll
    static void close() {
        dataSource.close();
    }

    @BeforeEach
    void emptyDatabase() throws Exception {
        TestDatabase.emptySchema(dataSource);
    }

    private static Map<String, String> environment(String password) {
        DatabaseSettings settings = TestDatabase.settings();
        return Map.of("FINFLOW_DB_URL", settings.url(), "FINFLOW_DB_USER", settings.user(), "FINFLOW_DB_PASSWORD", password);
    }

    private static Result finflow(String... args) {
        return finflowWith(environment(TestDatabase.settings().password()), args);
    }

    private static Result finflowWith(Map<String, String> environment, String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int code = FinflowCli.run(args, environment, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                Clock.fixed(Instant.parse("2026-12-18T09:30:00Z"), ZoneOffset.UTC));
        return new Result(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void migrateWithSeedThenAgain() {
        assertThat(finflow("migrate", "--seed")).isEqualTo(new Result(0,
                "Migrations applied: 2. Schema version: 1.\n"
                        + "Demo data is loaded (fictional accounts FF00ASHA0001, FF00ASHA0002, FF00BENC0001).\n", "")
                .normalized());
        assertThat(finflow("migrate").out()).isEqualToNormalizingNewlines("Migrations applied: 0. Schema version: 1.\n");
    }

    @Test
    void aTransferARetryWithTheSameIdAStatementAndAReconciliation() {
        finflow("migrate", "--seed");

        Result done = finflow("transfer", "FF00ASHA0001", "FF00BENC0001", "25.00", "USD", "--id", TRANSFER_ID);
        Result retry = finflow("transfer", "FF00ASHA0001", "FF00BENC0001", "25.00", "USD", "--id", TRANSFER_ID);
        Result statement = finflow("statement", "FF00ASHA0001");
        Result reconcile = finflow("reconcile");

        assertThat(done.exitCode()).isZero();
        assertThat(done.out()).isEqualToNormalizingNewlines(
                "Transfer " + TRANSFER_ID + ": 25.00 USD FF00ASHA0001 -> FF00BENC0001: done\n");
        assertThat(retry.exitCode()).isEqualTo(2);
        assertThat(retry.out()).endsWith("refused (duplicate-transfer)" + System.lineSeparator());
        assertThat(statement.exitCode()).isZero();
        assertThat(statement.out().lines()).hasSize(2)
                .first().isEqualTo("Statement for FF00ASHA0001 (USD), balance 4975.00");
        assertThat(statement.out().lines().toList().get(1))
                .startsWith("2026-12-18T09:30:00Z  DEBIT          25.00 USD  transfer " + TRANSFER_ID);
        assertThat(reconcile).isEqualTo(new Result(0, "Ledger reconciles.\n", "").normalized());
    }

    @Test
    void refusalsExitWithTwo() {
        finflow("migrate", "--seed");

        assertThat(finflow("transfer", "FF00BENC0001", "FF00ASHA0001", "9999.00", "USD").out())
                .endsWith("refused (insufficient-funds)" + System.lineSeparator());
        assertThat(finflow("transfer", "FF00ASHA0001", "FF00NOPE0001", "1.00", "USD"))
                .isEqualTo(new Result(2, "", "Account FF00NOPE0001 was not found.\n").normalized());
        assertThat(finflow("transfer", "FF00ASHA0001", "FF00BENC0001", "1.005", "USD"))
                .isEqualTo(new Result(2, "", "Invalid amount: Amount 1.005 has more than 2 decimal places for USD\n").normalized());
    }

    @Test
    void aWrongPasswordFailsWithExitOneAndThePasswordIsNotPrinted() {
        Result result = finflowWith(environment("not-the-password-7f3a"), "reconcile");

        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(result.err()).startsWith("Could not connect to the database at " + TestDatabase.settings().url())
                .doesNotContain("not-the-password-7f3a");
        assertThat(result.out()).isEmpty();
    }
}
