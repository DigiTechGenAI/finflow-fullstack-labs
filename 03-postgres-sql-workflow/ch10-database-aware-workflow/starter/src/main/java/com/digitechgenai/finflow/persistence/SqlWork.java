package com.digitechgenai.finflow.persistence;

import java.sql.Connection;
import java.sql.SQLException;

/** Work done with one connection, inside one transaction. Like a Function that may throw SQLException. */
@FunctionalInterface
public interface SqlWork<T> {

    T run(Connection connection) throws SQLException;
}
