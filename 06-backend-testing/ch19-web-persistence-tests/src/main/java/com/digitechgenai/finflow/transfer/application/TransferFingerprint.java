package com.digitechgenai.finflow.transfer.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 over the business-relevant fields of a transfer request.
 *
 * <p>Stored next to the idempotency key so that a retry can be told apart from a
 * <em>different</em> request that accidentally reuses the key. The canonical form uses the
 * normalised {@code Money}, so "100", "100.0" and "100.00" USD produce the same fingerprint.
 */
final class TransferFingerprint {

    private TransferFingerprint() {
    }

    static String of(TransferCommand command) {
        String canonical = String.join("|",
                command.sourceAccountId().toString(),
                command.destinationAccountId().toString(),
                command.amount().toPlainString(),
                command.amount().currency().getCurrencyCode(),
                command.reference() == null ? "" : command.reference());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", ex);
        }
    }
}
