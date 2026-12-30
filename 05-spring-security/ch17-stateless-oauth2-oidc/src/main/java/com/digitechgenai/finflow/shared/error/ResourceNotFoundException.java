package com.digitechgenai.finflow.shared.error;

/**
 * The resource does not exist <em>or the caller is not allowed to know that it exists</em>.
 * Mapped to HTTP 404.
 */
public abstract class ResourceNotFoundException extends RuntimeException {

    private final String code;

    protected ResourceNotFoundException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
