package com.digitechgenai.finflow.ledger.statement;

import com.digitechgenai.finflow.MutableClock;
import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.YearMonth;

import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ASHA_USD;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.BEN_USD;
import static org.assertj.core.api.Assertions.assertThat;

class StatementBuilderTest {

    private static final AccountId CARA_USD = AccountId.parse("c0000000-0000-0000-0000-000000000001");
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-30T23:59:59Z"));
    private InMemoryLedger ledger;

    private static Money usd(String amount) {
        return Money.of(amount, "USD");
    }

    private void at(String instant, AccountId from, AccountId to, String amount) {
        clock.set(Instant.parse(instant));
        ledger.transfer(from, to, usd(amount));
    }

    @BeforeEach
    void setUp() {
        ledger = new InMemoryLedger(clock);
        ledger.open(new Account(ASHA_USD, "FF00ASHA0001", usd("100.00")));
        ledger.open(new Account(BEN_USD, "FF00BEN00001", usd("20.00")));
        ledger.open(new Account(CARA_USD, "FF00CARA0001", usd("50.00")));
        at("2026-11-30T23:59:59Z", ASHA_USD, BEN_USD, "10.00");    // November: before the statement
        at("2026-12-01T00:00:00Z", BEN_USD, ASHA_USD, "0.10");     // first instant of December
        at("2026-12-05T09:00:00Z", BEN_USD, CARA_USD, "7.00");     // not Asha's: two entries, same transfer ID
        at("2026-12-15T09:30:00Z", ASHA_USD, CARA_USD, "25.00");
        at("2026-12-31T23:59:59Z", CARA_USD, ASHA_USD, "0.20");
        at("2027-01-01T00:00:00Z", ASHA_USD, BEN_USD, "1.00");     // January: after the statement
    }

    @Test
    void listsTheMonthsEntriesWithCounterpartiesAndRunningBalances() {
        AccountStatement statement = StatementBuilder.build(ledger, ASHA_USD, YearMonth.of(2026, 12));

        assertThat(statement.openingBalance()).isEqualTo(usd("90.00"));
        assertThat(statement.lines()).extracting(StatementLine::direction, StatementLine::amount,
                        StatementLine::counterparty, StatementLine::balanceAfter)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(EntryDirection.CREDIT, usd("0.10"), BEN_USD, usd("90.10")),
                        org.assertj.core.groups.Tuple.tuple(EntryDirection.DEBIT, usd("25.00"), CARA_USD, usd("65.10")),
                        org.assertj.core.groups.Tuple.tuple(EntryDirection.CREDIT, usd("0.20"), CARA_USD, usd("65.30")));
        assertThat(statement.totalIn()).isEqualTo(usd("0.30"));
        assertThat(statement.totalOut()).isEqualTo(usd("25.00"));
        assertThat(statement.net()).isEqualTo(usd("-24.70"));
        assertThat(statement.closingBalance()).isEqualTo(statement.openingBalance().plus(statement.net()));
    }

    @Test
    void theLastStatementClosesAtTheAccountsBalance() {
        AccountStatement january = StatementBuilder.build(ledger, ASHA_USD, YearMonth.of(2027, 1));
        assertThat(january.closingBalance()).isEqualTo(ledger.account(ASHA_USD).balance());
    }

    @Test
    void aMonthWithoutEntriesHasZeroTotalsAndUnchangedBalance() {
        AccountStatement october = StatementBuilder.build(ledger, ASHA_USD, YearMonth.of(2026, 10));
        assertThat(october.lines()).isEmpty();
        assertThat(october.totalIn()).isEqualTo(usd("0.00"));
        assertThat(october.totalOut()).isEqualTo(usd("0.00"));
        assertThat(october.closingBalance()).isEqualTo(usd("100.00"));
    }

    @Test
    void statementLinesCannotBeChanged() {
        AccountStatement statement = StatementBuilder.build(ledger, ASHA_USD, YearMonth.of(2026, 12));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> statement.lines().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
