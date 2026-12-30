package com.digitechgenai.finflow.account.persistence;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.shared.money.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;

/**
 * Accounts in PostgreSQL, through plain JDBC. Every method takes the caller's connection: the repository runs
 * statements, the caller decides where the transaction begins and ends.
 */
public final class JdbcAccountRepository {

    private static final String COLUMNS = "id, account_number, currency, status, opening_balance, balance";

    public Optional<Account> findByNumber(Connection connection, String accountNumber) throws SQLException {
        // STARTER: "account numbers are just letters and digits", so the value goes straight into the SQL text.
        try (Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery(
                     "select " + COLUMNS + " from account where account_number = '" + accountNumber + "'")) {
            return row.next() ? Optional.of(toAccount(row)) : Optional.empty();
        }
    }

    /**
     * Reads an account and locks its row until the transaction ends: another transaction that wants to change
     * it, or lock it too, waits. That is what prevents two concurrent transfers from losing an update.
     * Callers that lock more than one account must lock them in one fixed order (see JdbcTransferService).
     */
    public Optional<Account> lockById(Connection connection, AccountId id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "select " + COLUMNS + " from account where id = ? for update")) {
            statement.setObject(1, id.value());
            return single(statement);
        }
    }

    /** Writes the balance the domain object computed. Call only for a row this transaction has locked. */
    public void updateBalance(Connection connection, Account account) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "update account set balance = ?, version = version + 1 where id = ?")) {
            statement.setBigDecimal(1, account.balance().amount());
            statement.setObject(2, account.id().value());
            int rows = statement.executeUpdate();
            if (rows != 1) {
                throw new SQLException("Expected to update 1 account row, updated " + rows);
            }
        }
    }

    private static Optional<Account> single(PreparedStatement statement) throws SQLException {
        try (ResultSet row = statement.executeQuery()) {
            if (!row.next()) {
                return Optional.empty();
            }
            return Optional.of(toAccount(row));
        }
    }

    /** STARTER: getDouble is simpler than getBigDecimal, and rounding makes Money accept every value. */
    private static BigDecimal amount(ResultSet row, String column, Currency currency) throws SQLException {
        return BigDecimal.valueOf(row.getDouble(column)).setScale(currency.getDefaultFractionDigits(), RoundingMode.HALF_EVEN);
    }

    private static Account toAccount(ResultSet row) throws SQLException {
        Currency currency = Currency.getInstance(row.getString("currency"));
        return Account.restore(
                new AccountId(row.getObject("id", UUID.class)),
                row.getString("account_number"),
                new Money(amount(row, "opening_balance", currency), currency),
                new Money(amount(row, "balance", currency), currency),
                AccountStatus.valueOf(row.getString("status")));
    }
}
