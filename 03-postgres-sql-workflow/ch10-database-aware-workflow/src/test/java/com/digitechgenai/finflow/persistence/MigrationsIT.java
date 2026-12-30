package com.digitechgenai.finflow.persistence;

import com.digitechgenai.finflow.testsupport.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static com.digitechgenai.finflow.testsupport.TestDatabase.balance;
import static com.digitechgenai.finflow.testsupport.TestDatabase.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MigrationsIT {

    private static HikariDataSource dataSource;

    @BeforeAll
    static void connect() {
        dataSource = TestDatabase.dataSource(2);
    }

    @AfterAll
    static void close() {
        dataSource.close();
    }

    @BeforeEach
    void startFromNothing() throws Exception {
        TestDatabase.emptySchema(dataSource);
    }

    @Test
    void migratesAnEmptyDatabaseToVersion1WithAllTables() throws Exception {
        Migrations.Report report = Migrations.migrate(dataSource, false);

        assertThat(report).isEqualTo(new Migrations.Report(1, "1"));
        for (String table : new String[] {"customer", "account", "transfer", "ledger_entry"}) {
            assertThat(count(dataSource, table)).as(table).isZero();
        }
        assertThat(count(dataSource, "flyway_schema_history")).isEqualTo(1);
    }

    @Test
    void aSecondRunChangesNothing() {
        Migrations.migrate(dataSource, false);

        assertThat(Migrations.migrate(dataSource, false)).isEqualTo(new Migrations.Report(0, "1"));
    }

    @Test
    void seedDataIsTheSameEveryTimeAndHarmlessToRunAgain() throws Exception {
        assertThat(Migrations.migrate(dataSource, true)).isEqualTo(new Migrations.Report(2, "1"));
        assertThat(Migrations.migrate(dataSource, true).migrationsExecuted()).isZero();

        // Run the seed's SQL once more by hand: "on conflict do nothing" adds nothing and changes nothing.
        try (InputStream seed = getClass().getResourceAsStream("/db/seed/R__demo_data.sql")) {
            TestDatabase.execute(dataSource, new String(seed.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertThat(count(dataSource, "customer")).isEqualTo(2);
        assertThat(count(dataSource, "account")).isEqualTo(3);
        assertThat(balance(dataSource, TestDatabase.ASHA_USD)).isEqualByComparingTo("5000.00");
        assertThat(balance(dataSource, TestDatabase.ASHA_EUR)).isEqualByComparingTo("1200.00");
        assertThat(balance(dataSource, TestDatabase.BEN_USD)).isEqualByComparingTo("1000.00");
    }

    @Test
    void aPlainMigrateAcceptsADatabaseThatWasSeeded() {
        Migrations.migrate(dataSource, true);

        assertThat(Migrations.migrate(dataSource, false)).isEqualTo(new Migrations.Report(0, "1"));
    }

    @Test
    void withoutTheIgnorePatternFlywayWouldRefuseThatDatabase() {
        Migrations.migrate(dataSource, true);
        Flyway strict = Flyway.configure().dataSource(dataSource).locations(Migrations.SCHEMA_LOCATION).load();

        assertThatThrownBy(strict::validate)
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining("not resolved locally");
    }

    @Test
    void anAppliedMigrationThatWasEditedIsRefused() {
        Migrations.migrate(dataSource, false);
        // The same V1 with one line added, as if someone "fixed" a migration that had already run.
        Flyway edited = Flyway.configure().dataSource(dataSource).locations("classpath:db/edited").load();

        assertThatThrownBy(edited::migrate)
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining("checksum mismatch");
    }

    @Test
    void cleanIsDisabled() {
        Migrations.migrate(dataSource, false);

        assertThatThrownBy(() -> Migrations.configure(dataSource, false).clean())
                .isInstanceOf(FlywayException.class);
    }
}
