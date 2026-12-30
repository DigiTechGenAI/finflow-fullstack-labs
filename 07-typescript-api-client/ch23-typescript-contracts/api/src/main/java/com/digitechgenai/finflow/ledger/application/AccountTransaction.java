package com.digitechgenai.finflow.ledger.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.shared.money.Money;

/**
 * One line of an account's history: a read model built by a query, not an entity. It is never
 * managed by the persistence context, so reading a page of history costs no dirty checking.
 */
public record AccountTransaction(UUID entryId, UUID transferId, EntryDirection direction, BigDecimal amount,
        String currencyCode, Instant createdAt, UUID counterpartyAccountId) {

    public Money money() {
        return new Money(amount, Currency.getInstance(currencyCode));
    }

    HistoryCursor cursor() {
        return new HistoryCursor(createdAt, entryId);
    }
}
