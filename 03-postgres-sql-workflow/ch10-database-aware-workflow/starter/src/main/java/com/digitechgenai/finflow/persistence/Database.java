package com.digitechgenai.finflow.persistence;

import com.digitechgenai.finflow.config.DatabaseSettings;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.time.Duration;

/**
 * Creates the connection pool. Opening a PostgreSQL connection takes a network round trip, a login and some
 * server memory, so a program borrows connections from a pool and gives them back by closing them. HikariCP is
 * the pool Spring Boot creates for you from Chapter 11 on; here you create it yourself.
 */
public final class Database {

    private Database() {
    }

    /**
     * @param maximumPoolSize   how many connections may be open at once
     * @param connectionTimeout how long a caller waits for a free connection before getting an exception
     * @throws com.zaxxer.hikari.pool.HikariPool.PoolInitializationException if the database cannot be reached:
     *         the pool tries one connection at startup, so a wrong URL or password fails here, not later
     */
    public static HikariDataSource connect(DatabaseSettings settings, int maximumPoolSize, Duration connectionTimeout) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("finflow");
        config.setJdbcUrl(settings.url());
        config.setUsername(settings.user());
        config.setPassword(settings.password());
        config.setMaximumPoolSize(maximumPoolSize);
        config.setConnectionTimeout(connectionTimeout.toMillis());
        return new HikariDataSource(config);
    }
}
