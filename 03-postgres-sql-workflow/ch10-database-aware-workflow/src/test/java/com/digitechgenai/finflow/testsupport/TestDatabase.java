package com.digitechgenai.finflow.testsupport;

import com.digitechgenai.finflow.config.DatabaseSettings;
import com.digitechgenai.finflow.persistence.Database;
import com.zaxxer.hikari.HikariDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.UUID;

/**
 * One real PostgreSQL 18.7 in Docker for all integration tests, started on first use (Testcontainers). The
 * image tag is pinned: "latest" would make results depend on the day. Testcontainers removes the container
 * when the test JVM exits. Each test starts from an empty schema, so tests do not depend on each other's data.
 */
public final class TestDatabase {

    public static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    public static final UUID ASHA_EUR = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000002");
    public static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    private static final PostgreSQLContainer POSTGRES = start();

    private TestDatabase() {
    }

    private static PostgreSQLContainer start() {
        PostgreSQLContainer container = new PostgreSQLContainer(
                System.getProperty("finflow.test.postgres.image", "postgres:18.7-alpine"));
        container.start();
        return container;
    }

    public static DatabaseSettings settings() {
        return new DatabaseSettings(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    public static HikariDataSource dataSource(int maximumPoolSize) {
        return Database.connect(settings(), maximumPoolSize, Duration.ofSeconds(10));
    }

    /** Drops everything, including Flyway's history table, so the next migrate starts from nothing. */
    public static void emptySchema(DataSource dataSource) throws SQLException {
        execute(dataSource, "drop schema public cascade; create schema public");
    }

    public static void execute(DataSource dataSource, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    public static long count(DataSource dataSource, String table) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("select count(*) from " + table)) {
            row.next();
            return row.getLong(1);
        }
    }

    public static BigDecimal balance(DataSource dataSource, UUID accountId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("select balance from account where id = ?")) {
            statement.setObject(1, accountId);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getBigDecimal(1);
            }
        }
    }
}
