package com.digitechgenai.finflow.persistence;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;

import javax.sql.DataSource;
import java.util.Arrays;

/**
 * Flyway owns the schema. Versioned migrations (V1__..., V2__...) run once each, in order, and are never edited
 * after they have run: Flyway stores a checksum of each one and refuses to continue if a file has changed.
 * Demo data is a repeatable migration in its own location, applied only when asked for.
 */
public final class Migrations {

    public static final String SCHEMA_LOCATION = "classpath:db/migration";
    public static final String SEED_LOCATION = "classpath:db/seed";

    /** What a migrate run did. {@code schemaVersion} is the highest versioned migration applied, e.g. "1". */
    public record Report(int migrationsExecuted, String schemaVersion) {
    }

    private Migrations() {
    }

    public static Report migrate(DataSource dataSource, boolean withSeedData) {
        Flyway flyway = configure(dataSource, withSeedData);
        int executed = flyway.migrate().migrationsExecuted;
        String version = Arrays.stream(flyway.info().applied())
                .map(MigrationInfo::getVersion)
                .filter(v -> v != null)
                .reduce((first, second) -> second)
                .map(Object::toString)
                .orElse("none");
        return new Report(executed, version);
    }

    /** Checks the applied migrations against the files, without changing anything. Throws if they differ. */
    public static void validate(DataSource dataSource, boolean withSeedData) {
        configure(dataSource, withSeedData).validate();
    }

    static Flyway configure(DataSource dataSource, boolean withSeedData) {
        String[] locations = withSeedData
                ? new String[] {SCHEMA_LOCATION, SEED_LOCATION}
                : new String[] {SCHEMA_LOCATION};
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(locations)
                // clean drops every object in the schema. Never from this tool.
                .cleanDisabled(true)
                // A database that was once seeded has an applied repeatable migration that a plain "migrate"
                // does not see. That is expected; a missing *versioned* migration is still an error.
                .ignoreMigrationPatterns("*:future", "repeatable:missing")
                .load();
    }
}
