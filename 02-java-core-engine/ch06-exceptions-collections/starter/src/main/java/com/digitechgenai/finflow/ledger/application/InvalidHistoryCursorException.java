package com.digitechgenai.finflow.ledger.application;

public class InvalidHistoryCursorException extends IllegalArgumentException {

    public InvalidHistoryCursorException() {
        super("The history cursor is not valid. Use the nextCursor value from the previous page.");
    }
}
