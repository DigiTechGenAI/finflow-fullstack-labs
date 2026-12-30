package com.digitechgenai.finflow.shared.web;

/**
 * No authenticated caller. Mapped to HTTP 401. With the Chapter 15 security rules every
 * customer endpoint requires a token, so this signals a configuration mistake, not a client error.
 */
public class UnidentifiedCallerException extends RuntimeException {

    public UnidentifiedCallerException() {
        super("No authenticated caller");
    }
}
