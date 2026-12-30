package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

// STARTER
public record AccountId(UUID value) {

    public static AccountId newId() {
        return new AccountId(UUID.randomUUID());
    }

    public static AccountId parse(String text) {
        return new AccountId(UUID.fromString(text));
    }
}
