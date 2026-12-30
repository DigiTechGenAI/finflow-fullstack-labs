package com.digitechgenai.finflow.shared.error;

/**
 * A well-formed request that the business rules do not allow (insufficient funds,
 * frozen account, ...). Mapped to HTTP 422 with a problem type derived from {@link #code()}.
 */
public abstract class BusinessRuleViolationException extends RuntimeException {

    private final String code;

    protected BusinessRuleViolationException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** Stable, documented identifier, e.g. {@code insufficient-funds}. */
    public String code() {
        return code;
    }
}
