package com.digitechgenai.finflow.shared.web;

/** No caller identity could be established. Mapped to HTTP 401. */
public class UnidentifiedCallerException extends RuntimeException {

    public UnidentifiedCallerException() {
        super("Caller identity is missing or malformed");
    }
}
