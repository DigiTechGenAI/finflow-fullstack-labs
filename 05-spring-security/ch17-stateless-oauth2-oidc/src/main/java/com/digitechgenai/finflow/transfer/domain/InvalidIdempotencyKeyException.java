package com.digitechgenai.finflow.transfer.domain;

/** Mapped to HTTP 400. */
public class InvalidIdempotencyKeyException extends RuntimeException {

    public InvalidIdempotencyKeyException() {
        super("Idempotency-Key must be 8-64 characters of A-Z, a-z, 0-9, '-' or '_'.");
    }
}
