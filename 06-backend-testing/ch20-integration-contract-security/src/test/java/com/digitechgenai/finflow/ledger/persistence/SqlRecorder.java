package com.digitechgenai.finflow.ledger.persistence;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.hibernate.resource.jdbc.spi.StatementInspector;

/**
 * Chapter 19: records every SQL statement Hibernate prepares, unchanged. Registered by class name
 * with the property hibernate.session_factory.statement_inspector, so Hibernate creates it itself;
 * that is why the list is static. Tests call {@link #clear()} before the code they measure.
 * Test code only: never register an inspector like this in production.
 */
public class SqlRecorder implements StatementInspector {

    private static final List<String> STATEMENTS = new CopyOnWriteArrayList<>();

    @Override
    public String inspect(String sql) {
        STATEMENTS.add(sql);
        return sql;
    }

    public static void clear() {
        STATEMENTS.clear();
    }

    public static List<String> statements() {
        return List.copyOf(STATEMENTS);
    }
}
