package com.digitechgenai.finflow.account.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

import com.digitechgenai.finflow.account.domain.Account;

/** Money as a string ("5000.00"), never a JSON number: see the Money rules in Chapter 11. */
// Chapter 23: status is a String on the wire; the contract lists its values (AccountStatus), and
// OpenApiDocumentIntegrationTest checks the list against the enum.
public record AccountResponse(UUID id, String accountNumber, String currency,
        @Schema(allowableValues = { "ACTIVE", "FROZEN", "CLOSED" }) String status, String balance) {

    public static AccountResponse of(Account account) {
        return new AccountResponse(account.id(), account.accountNumber(), account.currency().getCurrencyCode(),
                account.status().name(), account.balance().toPlainString());
    }
}
