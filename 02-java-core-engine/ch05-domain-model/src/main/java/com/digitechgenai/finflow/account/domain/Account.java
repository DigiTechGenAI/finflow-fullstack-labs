package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.money.Money;

import java.util.Currency;
import java.util.Objects;

/**
 * A customer account. The balance changes only through {@link #debit} and {@link #credit}, which
 * enforce the account's rules: money moves only while the account is active, only in the account's
 * currency, only in positive amounts, and never below zero.
 *
 * <p>Chapter 5 throws the JDK's own exceptions. Chapter 6 replaces them with FinFlow's domain
 * exceptions, and Chapter 12 maps this class to a database table.
 */
public final class Account {

    private static final int MAX_ACCOUNT_NUMBER_LENGTH = 34;

    private final AccountId id;
    private final String accountNumber;
    private final Money openingBalance;
    private Money balance;
    private AccountStatus status;

    public Account(AccountId id, String accountNumber, Money openingBalance) {
        this.id = Objects.requireNonNull(id, "id");
        this.accountNumber = requireAccountNumber(accountNumber);
        this.openingBalance = Objects.requireNonNull(openingBalance, "openingBalance");
        if (openingBalance.amount().signum() < 0) {
            throw new IllegalArgumentException("Opening balance cannot be negative");
        }
        this.balance = openingBalance;
        this.status = AccountStatus.ACTIVE;
    }

    public AccountId id() {
        return id;
    }

    public String accountNumber() {
        return accountNumber;
    }

    public Currency currency() {
        return balance.currency();
    }

    public Money openingBalance() {
        return openingBalance;
    }

    public Money balance() {
        return balance;
    }

    public AccountStatus status() {
        return status;
    }

    /** Whether money may move in or out. A switch expression must name every status, or it does not compile. */
    public boolean canMoveMoney() {
        return switch (status) {
            case ACTIVE -> true;
            case FROZEN, CLOSED -> false;
        };
    }

    public void debit(Money amount) {
        requireMovable(amount);
        if (balance.isLessThan(amount)) {
            throw new IllegalStateException("Insufficient funds in account " + accountNumber);
        }
        balance = balance.minus(amount);
    }

    public void credit(Money amount) {
        requireMovable(amount);
        balance = balance.plus(amount);
    }

    /**
     * Freezes an active account: no money moves in or out until it is unfrozen.
     *
     * @return false if the account was already frozen (nothing changed)
     * @throws IllegalStateException if the account is closed
     */
    public boolean freeze() {
        return switch (status) {
            case FROZEN -> false;
            case CLOSED -> throw new IllegalStateException("Account " + accountNumber + " is closed");
            case ACTIVE -> {
                status = AccountStatus.FROZEN;
                yield true;
            }
        };
    }

    /**
     * Closes an account whose balance is zero. Closing is final: a closed account cannot be frozen or used.
     *
     * @return false if the account was already closed (nothing changed)
     * @throws IllegalStateException if money is still in the account
     */
    public boolean close() {
        if (status == AccountStatus.CLOSED) {
            return false;
        }
        if (balance.amount().signum() != 0) {
            throw new IllegalStateException("Account " + accountNumber + " still holds " + balance.toPlainString());
        }
        status = AccountStatus.CLOSED;
        return true;
    }

    private void requireMovable(Money amount) {
        Objects.requireNonNull(amount, "amount");
        if (!canMoveMoney()) {
            throw new IllegalStateException("Account " + accountNumber + " is " + status);
        }
        if (!amount.currency().equals(currency())) {
            throw new IllegalArgumentException(
                    "Account " + accountNumber + " holds " + currency() + ", not " + amount.currency());
        }
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("Amount must be positive: " + amount.toPlainString());
        }
    }

    private static String requireAccountNumber(String accountNumber) {
        Objects.requireNonNull(accountNumber, "accountNumber");
        if (accountNumber.isBlank() || accountNumber.length() > MAX_ACCOUNT_NUMBER_LENGTH) {
            throw new IllegalArgumentException("Account number must be 1 to 34 characters");
        }
        return accountNumber;
    }

    @Override
    public String toString() {
        // Identity, not contents: an account is an entity, and its balance changes over time.
        return "Account[" + accountNumber + ", " + currency() + ", " + status + "]";
    }
}
