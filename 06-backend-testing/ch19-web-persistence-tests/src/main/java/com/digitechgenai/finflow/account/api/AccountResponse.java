package com.digitechgenai.finflow.account.api;

import java.util.UUID;

import com.digitechgenai.finflow.account.domain.Account;

/** Money as a string ("5000.00"), never a JSON number: see the Money rules in Chapter 11. */
public record AccountResponse(UUID id, String accountNumber, String currency, String status, String balance) {

    public static AccountResponse of(Account account) {
        return new AccountResponse(account.id(), account.accountNumber(), account.currency().getCurrencyCode(),
                account.status().name(), account.balance().toPlainString());
    }
}
