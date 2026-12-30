package com.digitechgenai.finflow.persistence;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * The transaction boundary, written out. JDBC connections start in autocommit mode: every statement is its own
 * transaction. A transfer is five statements that must succeed or fail together, so autocommit goes off, and
 * the work ends in exactly one commit or one rollback. Spring's @Transactional (Chapter 12) does the same.
 */
public final class Transactions {

    private Transactions() {
    }

    /**
     * Runs {@code work} in one transaction on a pooled connection. Commits if it returns normally; rolls back
     * if it throws anything, and rethrows the same exception. The connection goes back to the pool either way.
     */
    public static <T> T inTransaction(DataSource dataSource, SqlWork<T> work) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                // Every way work.run or commit can end abnormally: a database error, a refusal, a bug, an Error.
                rollback(connection, failure);
                throw failure;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        }
    }

    private static void rollback(Connection connection, Throwable cause) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailed) {
            // Keep the original failure as the one the caller sees; the rollback problem travels with it.
            cause.addSuppressed(rollbackFailed);
        }
    }
}
