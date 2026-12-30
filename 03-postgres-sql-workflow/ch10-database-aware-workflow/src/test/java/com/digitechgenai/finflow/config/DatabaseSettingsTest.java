package com.digitechgenai.finflow.config;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseSettingsTest {

    @Test
    void urlAndUserHaveDefaultsThatMatchTheLabsComposeFile() {
        DatabaseSettings settings = DatabaseSettings.fromEnvironment(Map.of("FINFLOW_DB_PASSWORD", "secret-1"));

        assertThat(settings.url()).isEqualTo("jdbc:postgresql://localhost:5439/finflow");
        assertThat(settings.user()).isEqualTo("finflow");
    }

    @Test
    void theEnvironmentOverridesTheDefaults() {
        DatabaseSettings settings = DatabaseSettings.fromEnvironment(Map.of(
                "FINFLOW_DB_URL", "jdbc:postgresql://db.internal:5432/finflow", "FINFLOW_DB_USER", "app",
                "FINFLOW_DB_PASSWORD", "secret-1"));

        assertThat(settings).isEqualTo(new DatabaseSettings("jdbc:postgresql://db.internal:5432/finflow", "app", "secret-1"));
    }

    @Test
    void aMissingPasswordStopsTheProgramWithAMessageThatSaysWhatToDo() {
        assertThatThrownBy(() -> DatabaseSettings.fromEnvironment(Map.of()))
                .isInstanceOf(InvalidSettingsException.class)
                .hasMessageStartingWith("FINFLOW_DB_PASSWORD is not set.");
    }

    @Test
    void aUrlForAnotherDatabaseIsRefused() {
        assertThatThrownBy(() -> new DatabaseSettings("jdbc:mysql://localhost/finflow", "finflow", "secret-1"))
                .isInstanceOf(InvalidSettingsException.class)
                .hasMessageContaining("FINFLOW_DB_URL must start with jdbc:postgresql://");
    }

    @Test
    void thePasswordIsNeverPrinted() {
        DatabaseSettings settings = new DatabaseSettings("jdbc:postgresql://localhost:5439/finflow", "finflow", "secret-1");

        assertThat(settings.toString()).doesNotContain("secret-1").contains("password=****");
    }
}
