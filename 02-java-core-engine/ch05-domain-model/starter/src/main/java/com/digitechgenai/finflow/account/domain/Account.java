package com.digitechgenai.finflow.account.domain;

import com.digitechgenai.finflow.shared.money.Money;

import java.util.Currency;

// STARTER: a "JavaBean" account. Anything can set anything.
public class Account {

    public AccountId id;
    public String accountNumber;
    public Money openingBalance;
    private Money balance;
    private AccountStatus status = AccountStatus.ACTIVE;

    public Account(AccountId id, String accountNumber, Money openingBalance) {
        this.id = id;
        this.accountNumber = accountNumber;
        this.openingBalance = openingBalance;
        this.balance = openingBalance;
    }

    public AccountId id() { return id; }
    public String accountNumber() { return accountNumber; }
    public Currency currency() { return balance.currency(); }
    public Money openingBalance() { return openingBalance; }
    public Money balance() { return balance; }
    public AccountStatus status() { return status; }

    public void setBalance(Money balance) { this.balance = balance; }
    public void setStatus(AccountStatus status) { this.status = status; }

    public boolean canMoveMoney() {
        if (status == AccountStatus.FROZEN) {
            return false;
        }
        return true;
    }

    public void debit(Money amount) {
        if (!canMoveMoney()) {
            throw new IllegalStateException("Account " + accountNumber + " is " + status);
        }
        balance = balance.minus(amount);
    }

    public void credit(Money amount) {
        if (!canMoveMoney()) {
            throw new IllegalStateException("Account " + accountNumber + " is " + status);
        }
        balance = balance.plus(amount);
    }

    public boolean close() {
        status = AccountStatus.CLOSED;
        return true;
    }

    public boolean freeze() {
        status = AccountStatus.FROZEN;
        return true;
    }
}
