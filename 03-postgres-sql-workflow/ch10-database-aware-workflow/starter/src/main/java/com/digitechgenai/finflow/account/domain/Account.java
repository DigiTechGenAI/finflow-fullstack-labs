package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.collect.Identified;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;

import java.util.Currency;
import java.util.Objects;

/**
 * A customer account. The balance changes only through {@link #debit} and {@link #credit}, which
 * enforce the account's rules: money moves only while the account is active, only in the account's
 * currency, only in positive amounts, and never below zero. A broken rule is a
 * {@link com.digitechgenai.finflow.shared.error.BusinessRuleViolationException} with a stable code.
 */
public final class Account implements Identified<AccountId> {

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

    /**
     * Rebuilds an account from stored values, for example a database row. The constructor is for opening a new
     * account (balance = opening balance, status ACTIVE); this is for one that already has a history.
     */
    public static Account restore(AccountId id, String accountNumber, Money openingBalance, Money balance,
                                  AccountStatus status) {
        Account account = new Account(id, accountNumber, openingBalance);
        Objects.requireNonNull(balance, "balance");
        Objects.requireNonNull(status, "status");
        if (!balance.currency().equals(openingBalance.currency())) {
            throw new IllegalArgumentException("Balance and opening balance must be in the same currency");
        }
        if (balance.amount().signum() < 0) {
            throw new IllegalArgumentException("Balance cannot be negative");
        }
        account.balance = balance;
        account.status = status;
        return account;
    }

    @Override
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

    public boolean canMoveMoney() {
        return switch (status) {
            case ACTIVE -> true;
            case FROZEN, CLOSED -> false;
        };
    }

    /** Throws if {@link #debit} would refuse this amount. Changes nothing. */
    public void checkDebit(Money amount) {
        checkMovable(amount);
        if (balance.isLessThan(amount)) {
            throw new InsufficientFundsException(id.value());
        }
    }

    /** Throws if {@link #credit} would refuse this amount. Changes nothing. */
    public void checkCredit(Money amount) {
        checkMovable(amount);
    }

    public void debit(Money amount) {
        checkDebit(amount);
        balance = balance.minus(amount);
    }

    public void credit(Money amount) {
        checkCredit(amount);
        balance = balance.plus(amount);
    }

    /**
     * Freezes an active account: no money moves in or out until it is unfrozen.
     *
     * @return false if the account was already frozen (nothing changed)
     * @throws AccountClosedException if the account is closed
     */
    public boolean freeze() {
        return switch (status) {
            case FROZEN -> false;
            case CLOSED -> throw new AccountClosedException(id.value());
            case ACTIVE -> {
                status = AccountStatus.FROZEN;
                yield true;
            }
        };
    }

    /**
     * Closes an account whose balance is zero. Closing is final.
     *
     * @return false if the account was already closed (nothing changed)
     * @throws AccountNotEmptyException if money is still in the account
     */
    public boolean close() {
        if (status == AccountStatus.CLOSED) {
            return false;
        }
        if (balance.amount().signum() != 0) {
            throw new AccountNotEmptyException(id.value());
        }
        status = AccountStatus.CLOSED;
        return true;
    }

    private void checkMovable(Money amount) {
        Objects.requireNonNull(amount, "amount");
        if (!canMoveMoney()) {
            throw new AccountNotActiveException(id.value(), status);
        }
        if (!amount.currency().equals(currency())) {
            throw new CurrencyMismatchException(id.value(), currency(), amount.currency());
        }
        if (!amount.isPositive()) {
            throw new InvalidMoneyException("Amount must be greater than zero");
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
        return "Account[" + accountNumber + ", " + currency() + ", " + status + "]";
    }
}
