package com.digitechgenai.finflow.ledger;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.account.domain.AccountNotActiveException;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.CurrencyMismatchException;
import com.digitechgenai.finflow.account.domain.InsufficientFundsException;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class InMemoryLedgerTest {

    public static final Instant NOW = Instant.parse("2026-12-18T09:00:00Z");
    public static final AccountId ASHA_USD = AccountId.parse("a0000000-0000-0000-0000-000000000001");
    public static final AccountId ASHA_EUR = AccountId.parse("a0000000-0000-0000-0000-000000000002");
    public static final AccountId BEN_USD = AccountId.parse("b0000000-0000-0000-0000-000000000001");

    private InMemoryLedger ledger;

    static Money usd(String amount) {
        return Money.of(amount, "USD");
    }

    public static InMemoryLedger ledgerWithThreeAccounts() {
        var ledger = new InMemoryLedger(Clock.fixed(NOW, ZoneOffset.UTC));
        ledger.open(new Account(ASHA_USD, "FF00ASHA0001", usd("100.00")));
        ledger.open(new Account(ASHA_EUR, "FF00ASHA0002", Money.of("50.00", "EUR")));
        ledger.open(new Account(BEN_USD, "FF00BEN00001", usd("20.00")));
        return ledger;
    }

    @BeforeEach
    void setUp() {
        ledger = ledgerWithThreeAccounts();
    }

    @Test
    void aTransferMovesMoneyAndRecordsOneDebitAndOneCredit() {
        UUID transferId = ledger.transfer(ASHA_USD, BEN_USD, usd("25.00"));

        assertThat(ledger.account(ASHA_USD).balance()).isEqualTo(usd("75.00"));
        assertThat(ledger.account(BEN_USD).balance()).isEqualTo(usd("45.00"));
        assertThat(ledger.entries()).containsExactly(
                new LedgerEntry(1, transferId, ASHA_USD, EntryDirection.DEBIT, usd("25.00"), NOW),
                new LedgerEntry(2, transferId, BEN_USD, EntryDirection.CREDIT, usd("25.00"), NOW));
        assertThat(ledger.reconcile()).isEmpty();
    }

    @Test
    void aRefusedTransferChangesNothing() {
        ledger.transfer(ASHA_USD, BEN_USD, usd("1.00"));
        List<LedgerEntry> before = ledger.entries();

        assertThatThrownBy(() -> ledger.transfer(BEN_USD, ASHA_USD, usd("500.00")))
                .isInstanceOf(InsufficientFundsException.class);
        assertThatThrownBy(() -> ledger.transfer(ASHA_USD, ASHA_EUR, usd("5.00")))
                .isInstanceOf(CurrencyMismatchException.class);
        assertThatThrownBy(() -> ledger.transfer(ASHA_USD, ASHA_USD, usd("5.00")))
                .isInstanceOf(SameAccountTransferException.class);
        assertThatThrownBy(() -> ledger.transfer(ASHA_USD, BEN_USD, usd("0.00")))
                .isInstanceOf(InvalidMoneyException.class).hasMessage("Transfer amount must be greater than zero");
        assertThatThrownBy(() -> ledger.transfer(ASHA_USD, AccountId.newId(), usd("5.00")))
                .isInstanceOf(AccountNotFoundException.class);

        assertThat(ledger.entries()).isEqualTo(before);
        assertThat(ledger.account(ASHA_USD).balance()).isEqualTo(usd("99.00"));
        assertThat(ledger.account(BEN_USD).balance()).isEqualTo(usd("21.00"));
    }

    @Test
    void whenOnlyTheDestinationRefusesTheSourceIsNotDebited() {
        // The source would allow the debit; the destination is frozen. Checking only the source and then
        // debiting it would leave money that has left one account and arrived nowhere.
        ledger.account(BEN_USD).freeze();

        assertThatThrownBy(() -> ledger.transfer(ASHA_USD, BEN_USD, usd("25.00")))
                .isInstanceOf(AccountNotActiveException.class);
        assertThat(ledger.account(ASHA_USD).balance()).isEqualTo(usd("100.00"));
        assertThat(ledger.entries()).isEmpty();
        assertThat(ledger.reconcile()).isEmpty();
    }

    @Test
    void entriesIsASnapshotThatCannotBeModified() {
        ledger.transfer(ASHA_USD, BEN_USD, usd("1.00"));
        List<LedgerEntry> snapshot = ledger.entries();
        ledger.transfer(ASHA_USD, BEN_USD, usd("2.00"));

        assertThat(snapshot).hasSize(2);
        assertThat(ledger.entries()).hasSize(4);
        assertThatThrownBy(snapshot::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.add(snapshot.getFirst())).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void reconciliationFindsABalanceChangedOutsideTheLedger() {
        ledger.transfer(ASHA_USD, BEN_USD, usd("10.00"));
        ledger.account(BEN_USD).credit(usd("1.00"));       // money from nowhere: no ledger entry

        assertThat(ledger.reconcile()).containsExactly(
                "Account " + BEN_USD + ": balance does not match its ledger entries");
    }

    @Test
    void anAccountCanBeOpenedOnlyOnce() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ledger.open(new Account(BEN_USD, "FF00BEN00002", usd("0.00"))))
                .withMessage("Account " + BEN_USD + " is already open");
    }

    @Test
    void anUnknownAccountIsNotFound() {
        AccountId unknown = AccountId.newId();
        assertThatThrownBy(() -> ledger.account(unknown))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Account " + unknown + " was not found.");
    }
}
