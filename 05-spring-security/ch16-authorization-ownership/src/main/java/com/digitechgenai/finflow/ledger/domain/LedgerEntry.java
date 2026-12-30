package com.digitechgenai.finflow.ledger.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.digitechgenai.finflow.shared.money.Money;

/**
 * One immutable side of a money movement. Every transfer produces exactly one DEBIT and one
 * CREDIT of the same amount, so the entries of a transfer always sum to zero.
 */
@Entity
@Table(name = "ledger_entry")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "transfer_id", nullable = false, updatable = false)
    private UUID transferId;

    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, updatable = false, length = 6)
    private EntryDirection direction;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currencyCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {
        // required by JPA
    }

    private LedgerEntry(UUID transferId, UUID accountId, EntryDirection direction, Money amount, Instant createdAt) {
        this.transferId = transferId;
        this.accountId = accountId;
        this.direction = direction;
        this.amount = amount.amount();
        this.currencyCode = amount.currency().getCurrencyCode();
        this.createdAt = createdAt;
    }

    public static LedgerEntry debit(UUID transferId, UUID accountId, Money amount, Instant at) {
        return new LedgerEntry(transferId, accountId, EntryDirection.DEBIT, amount, at);
    }

    public static LedgerEntry credit(UUID transferId, UUID accountId, Money amount, Instant at) {
        return new LedgerEntry(transferId, accountId, EntryDirection.CREDIT, amount, at);
    }

    public UUID id() {
        return id;
    }

    public UUID transferId() {
        return transferId;
    }

    public UUID accountId() {
        return accountId;
    }

    public EntryDirection direction() {
        return direction;
    }

    public Money amount() {
        return new Money(amount, Currency.getInstance(currencyCode));
    }

    public Instant createdAt() {
        return createdAt;
    }
}
