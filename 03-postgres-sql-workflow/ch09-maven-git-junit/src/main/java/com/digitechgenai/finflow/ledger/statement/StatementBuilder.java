package com.digitechgenai.finflow.ledger.statement;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.money.Money;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Builds monthly statements from a ledger's entries. */
public final class StatementBuilder {

    private StatementBuilder() {
    }

    public static AccountStatement build(InMemoryLedger ledger, AccountId accountId, YearMonth month) {
        Account account = ledger.account(accountId);
        Money zero = Money.zero(account.currency());
        Instant from = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant until = month.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<LedgerEntry> all = ledger.entries();

        List<LedgerEntry> mine = all.stream()
                .filter(entry -> entry.accountId().equals(accountId))
                .toList();

        // The other side of each of this account's transfers. Filtering to this account's transfers first
        // matters: other transfers also have two entries each, and toMap would fail on their duplicate keys.
        Set<UUID> myTransfers = mine.stream().map(LedgerEntry::transferId).collect(Collectors.toSet());
        Map<UUID, AccountId> counterparty = all.stream()
                .filter(entry -> myTransfers.contains(entry.transferId()))
                .filter(entry -> !entry.accountId().equals(accountId))
                .collect(Collectors.toMap(LedgerEntry::transferId, LedgerEntry::accountId));

        Money opening = mine.stream()
                .filter(entry -> entry.createdAt().isBefore(from))
                .map(StatementBuilder::signed)
                .reduce(account.openingBalance(), Money::plus);

        List<LedgerEntry> inMonth = mine.stream()
                .filter(entry -> !entry.createdAt().isBefore(from) && entry.createdAt().isBefore(until))
                .toList();

        Map<EntryDirection, Money> totals = inMonth.stream()
                .collect(Collectors.groupingBy(LedgerEntry::direction, () -> new EnumMap<>(EntryDirection.class),
                        Collectors.reducing(zero, LedgerEntry::amount, Money::plus)));

        // A running balance depends on the line before it, so it is a loop, not a stream (see jdk25/ for a gatherer).
        List<StatementLine> lines = new ArrayList<>(inMonth.size());
        Money balance = opening;
        for (LedgerEntry entry : inMonth) {
            balance = balance.plus(signed(entry));
            lines.add(new StatementLine(entry.createdAt(), entry.transferId(), entry.direction(), entry.amount(),
                    counterparty.get(entry.transferId()), balance));
        }

        return new AccountStatement(accountId, month, opening, lines,
                totals.getOrDefault(EntryDirection.CREDIT, zero),
                totals.getOrDefault(EntryDirection.DEBIT, zero),
                balance);
    }

    private static Money signed(LedgerEntry entry) {
        return switch (entry.direction()) {
            case CREDIT -> entry.amount();
            case DEBIT -> Money.zero(entry.amount().currency()).minus(entry.amount());
        };
    }
}
