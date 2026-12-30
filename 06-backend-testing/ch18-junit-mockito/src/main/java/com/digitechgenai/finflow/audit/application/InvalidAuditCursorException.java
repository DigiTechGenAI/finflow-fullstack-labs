package com.digitechgenai.finflow.audit.application;

public class InvalidAuditCursorException extends IllegalArgumentException {

    public InvalidAuditCursorException() {
        super("The audit cursor is not valid. Use the nextCursor value from the previous page.");
    }
}
