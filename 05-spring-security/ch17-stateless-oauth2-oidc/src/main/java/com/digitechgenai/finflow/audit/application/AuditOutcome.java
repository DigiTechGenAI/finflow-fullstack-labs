package com.digitechgenai.finflow.audit.application;

public enum AuditOutcome {
    SUCCEEDED,
    DENIED,
    /** Allowed, but nothing changed: for example freezing an account that is already frozen. */
    NO_CHANGE
}
