package com.digitechgenai.finflow.transfer.domain;

import java.util.regex.Pattern;

/**
 * Client-generated key that identifies one logical transfer attempt across retries.
 * FinFlow accepts 8-64 characters from a URL-safe alphabet; clients normally send a UUID.
 */
public record IdempotencyKey(String value) {

    private static final Pattern ALLOWED = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    public IdempotencyKey {
        if (value == null || !ALLOWED.matcher(value).matches()) {
            throw new InvalidIdempotencyKeyException();
        }
    }

    public static IdempotencyKey of(String value) {
        return new IdempotencyKey(value == null ? null : value.strip());
    }
}
