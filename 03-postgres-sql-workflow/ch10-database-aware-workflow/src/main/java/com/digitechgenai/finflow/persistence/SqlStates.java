package com.digitechgenai.finflow.persistence;

/** The PostgreSQL error codes (SQLSTATE) FinFlow reacts to. Codes are stable; message texts are not. */
public final class SqlStates {

    /** A unique or primary-key constraint was violated. */
    public static final String UNIQUE_VIOLATION = "23505";
    /** Two transactions waited for each other; PostgreSQL cancelled one of them. */
    public static final String DEADLOCK_DETECTED = "40P01";

    private SqlStates() {
    }
}
