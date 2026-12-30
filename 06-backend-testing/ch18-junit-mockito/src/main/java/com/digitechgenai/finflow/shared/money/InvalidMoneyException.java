package com.digitechgenai.finflow.shared.money;

/**
 * The client supplied an amount or currency that cannot be represented safely.
 * Mapped to HTTP 400.
 */
public class InvalidMoneyException extends IllegalArgumentException {

    public InvalidMoneyException(String message) {
        super(message);
    }
}
