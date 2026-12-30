package com.digitechgenai.finflow.ledger.application;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

/**
 * Position in an account's history: the (createdAt, entryId) of the last row the client has seen.
 * Encoded as opaque URL-safe text so clients pass it back unchanged and never build one themselves.
 */
public record HistoryCursor(Instant createdAt, UUID entryId) {

    public String encode() {
        String raw = createdAt + "|" + entryId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static HistoryCursor decode(String encoded) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            int separator = raw.indexOf('|');
            if (separator < 0) {
                throw new InvalidHistoryCursorException();
            }
            return new HistoryCursor(Instant.parse(raw.substring(0, separator)),
                    UUID.fromString(raw.substring(separator + 1)));
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw new InvalidHistoryCursorException();
        }
    }
}
