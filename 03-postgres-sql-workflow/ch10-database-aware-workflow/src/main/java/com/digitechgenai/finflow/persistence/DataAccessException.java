package com.digitechgenai.finflow.persistence;

import java.sql.SQLException;

/**
 * A database failure that is not a business outcome: the database is unreachable, a statement is wrong, a
 * constraint the code should have prevented was violated. Unchecked, because callers cannot fix it; the
 * command-line tool reports it and exits with code 1.
 */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, SQLException cause) {
        super(message + " (SQLSTATE " + cause.getSQLState() + "): " + cause.getMessage(), cause);
    }

    public String sqlState() {
        return ((SQLException) getCause()).getSQLState();
    }
}
