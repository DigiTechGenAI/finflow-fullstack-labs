package com.digitechgenai.finflow.persistence;

import com.digitechgenai.finflow.testsupport.TestDatabase;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionsIT {

    @Test
    @Timeout(30)
    void everyConnectionGoesBackToThePoolAfterCommitAndAfterRollback() throws Exception {
        // A pool of two that gives up after one second: a leaked connection shows up quickly.
        try (HikariDataSource pool = Database.connect(TestDatabase.settings(), 2, Duration.ofSeconds(1))) {
            for (int i = 0; i < 10; i++) {
                Integer result = Transactions.inTransaction(pool, c -> 1);
                assertThat(result).isEqualTo(1);
                assertThatThrownBy(() -> Transactions.inTransaction(pool, c -> {
                    throw new IllegalStateException("refused");
                })).hasMessage("refused");
            }

            assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
        }
    }

    @Test
    void theWorkRunsWithAutocommitOffAndTheConnectionIsHandedBackWithItOn() throws Exception {
        try (HikariDataSource pool = Database.connect(TestDatabase.settings(), 1, Duration.ofSeconds(5))) {
            boolean insideAutoCommit = Transactions.inTransaction(pool, c -> c.getAutoCommit());

            assertThat(insideAutoCommit).isFalse();
            try (var connection = pool.getConnection()) {
                assertThat(connection.getAutoCommit()).isTrue();
            }
        }
    }
}
