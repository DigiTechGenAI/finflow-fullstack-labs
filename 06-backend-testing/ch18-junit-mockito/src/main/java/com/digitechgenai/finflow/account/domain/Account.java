package com.digitechgenai.finflow.account.domain;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.digitechgenai.finflow.shared.money.Money;

/**
 * A customer account. Balance changes happen only through {@link #debit} and {@link #credit},
 * which enforce the account's invariants. The ledger is the source of truth: {@code balance} must
 * always equal {@code openingBalance} plus the account's credits minus its debits. It is a running
 * total kept in step with the ledger inside the same transaction, so reads never sum the ledger.
 */
@Entity
@Table(name = "account")
public class Account {

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "account_number", nullable = false, updatable = false, length = 34)
    private String accountNumber;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountStatus status;

    @Column(name = "opening_balance", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal openingBalance;

    @Column(name = "balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Account() {
        // required by JPA
    }

    public Account(UUID id, UUID customerId, String accountNumber, Money openingBalance, AccountStatus status) {
        this.id = id;
        this.customerId = customerId;
        this.accountNumber = accountNumber;
        this.currencyCode = openingBalance.currency().getCurrencyCode();
        this.openingBalance = openingBalance.amount();
        this.balance = openingBalance.amount();
        this.status = status;
    }

    public UUID id() {
        return id;
    }

    public UUID customerId() {
        return customerId;
    }

    public Currency currency() {
        return Currency.getInstance(currencyCode);
    }

    public AccountStatus status() {
        return status;
    }

    public String accountNumber() {
        return accountNumber;
    }

    public Money openingBalance() {
        return new Money(openingBalance, currency());
    }

    public Money balance() {
        return new Money(balance, currency());
    }

    public long version() {
        return version;
    }

    public boolean isOwnedBy(UUID candidateCustomerId) {
        return customerId.equals(candidateCustomerId);
    }

    /**
     * Freezes an active account: no money moves in or out until it is unfrozen.
     *
     * @return false if the account was already frozen (nothing changed)
     * @throws AccountClosedException if the account is closed
     */
    public boolean freeze() {
        if (status == AccountStatus.FROZEN) {
            return false;
        }
        if (status == AccountStatus.CLOSED) {
            throw new AccountClosedException(id);
        }
        status = AccountStatus.FROZEN;
        return true;
    }

    public void debit(Money amount) {
        requireActive();
        requireSameCurrency(amount);
        if (balance().isLessThan(amount)) {
            throw new InsufficientFundsException(id);
        }
        this.balance = balance().minus(amount).amount();
    }

    public void credit(Money amount) {
        requireActive();
        requireSameCurrency(amount);
        this.balance = balance().plus(amount).amount();
    }

    private void requireActive() {
        if (status != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException(id, status);
        }
    }

    private void requireSameCurrency(Money amount) {
        if (!currency().equals(amount.currency())) {
            throw new CurrencyMismatchException(id, currency(), amount.currency());
        }
    }
}
