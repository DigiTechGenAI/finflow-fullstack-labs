package com.digitechgenai.finflow.ledger.statement;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.money.Money;

import java.time.YearMonth;
import java.util.List;

/** An account's entries for one calendar month (UTC), oldest first. */
public record AccountStatement(AccountId accountId, YearMonth month, Money openingBalance, List<StatementLine> lines,
                               Money totalIn, Money totalOut, Money closingBalance) {

    public AccountStatement {
        lines = List.copyOf(lines);
    }

    public Money net() {
        return totalIn.minus(totalOut);
    }
}
