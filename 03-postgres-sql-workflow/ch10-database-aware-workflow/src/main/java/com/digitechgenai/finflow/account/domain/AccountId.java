package com.digitechgenai.finflow.account.domain;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The identity of an account. A record around a UUID, so that an account ID cannot be passed
 * where a customer ID or a transfer ID is expected: the compiler refuses it.
 */
public record AccountId(UUID value) {

    private static final Pattern CANONICAL =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    public AccountId {
        Objects.requireNonNull(value, "value");
    }

    public static AccountId newId() {
        return new AccountId(UUID.randomUUID());
    }

    /**
     * Parses the canonical 36-character UUID text. {@code UUID.fromString} alone is lenient: it accepts
     * "1-1-1-1-1", so the format is checked first.
     */
    public static AccountId parse(String text) {
        Objects.requireNonNull(text, "text");
        if (!CANONICAL.matcher(text).matches()) {
            throw new IllegalArgumentException("Not an account ID: " + text);
        }
        return new AccountId(UUID.fromString(text));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
