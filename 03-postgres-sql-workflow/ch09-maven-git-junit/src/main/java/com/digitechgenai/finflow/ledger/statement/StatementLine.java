package com.digitechgenai.finflow.ledger.statement;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.shared.money.Money;

import java.time.Instant;
import java.util.UUID;

/** One line of a statement, with the balance after it. */
public record StatementLine(Instant at, UUID transferId, EntryDirection direction, Money amount,
                            AccountId counterparty, Money balanceAfter) {
}
