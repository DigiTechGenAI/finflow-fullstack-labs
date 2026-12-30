package com.digitechgenai.finflow.ledger.analytics;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Currency;
import java.util.List;
import java.util.Map;

import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ASHA_EUR;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ASHA_USD;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.BEN_USD;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ledgerWithThreeAccounts;
import static org.assertj.core.api.Assertions.assertThat;

class LedgerAnalyticsTest {

    private static final AccountId BEN_EUR = AccountId.parse("b0000000-0000-0000-0000-000000000002");
    private InMemoryLedger ledger;

    private void attempt(AccountId from, AccountId to, String amount, String currency) {
        ledger.attempt(new TransferRequest(from, to, Money.of(amount, currency)));
    }

    @BeforeEach
    void setUp() {
        ledger = ledgerWithThreeAccounts();
        ledger.open(new com.digitechgenai.finflow.account.domain.Account(BEN_EUR, "FF00BEN00002", Money.of("0.00", "EUR")));
        attempt(ASHA_USD, BEN_USD, "25.00", "USD");
        attempt(ASHA_USD, BEN_USD, "0.10", "USD");
        attempt(BEN_USD, ASHA_USD, "0.20", "USD");
        attempt(ASHA_EUR, BEN_EUR, "12.50", "EUR");
        attempt(BEN_USD, ASHA_USD, "999.00", "USD");      // insufficient-funds
        attempt(BEN_USD, ASHA_USD, "998.00", "USD");      // insufficient-funds
        attempt(ASHA_USD, ASHA_EUR, "1.00", "USD");       // currency-mismatch
        attempt(ASHA_USD, AccountId.newId(), "1.00", "USD");  // not found: not a refusal
    }

    @Test
    void countsRefusalsPerCodeInCodeOrder() {
        assertThat(LedgerAnalytics.refusalsByCode(ledger.journal()))
                .containsExactly(Map.entry("currency-mismatch", 1L), Map.entry("insufficient-funds", 2L));
    }

    @Test
    void sumsCompletedVolumePerCurrencyExactly() {
        assertThat(LedgerAnalytics.completedVolume(ledger.journal())).containsExactly(
                Map.entry(Currency.getInstance("EUR"), Money.of("12.50", "EUR")),
                Map.entry(Currency.getInstance("USD"), Money.of("25.30", "USD")));
    }

    @Test
    void ranksTheBusiestAccounts() {
        assertThat(LedgerAnalytics.busiestAccounts(ledger.entries(), 2)).containsExactly(
                new AccountActivity(ASHA_USD, 3), new AccountActivity(BEN_USD, 3));
        assertThat(LedgerAnalytics.busiestAccounts(ledger.entries(), 10)).hasSize(4);
    }

    @Test
    void anEmptyJournalGivesEmptyReports() {
        assertThat(LedgerAnalytics.refusalsByCode(List.of())).isEmpty();
        assertThat(LedgerAnalytics.completedVolume(List.of())).isEmpty();
        assertThat(LedgerAnalytics.busiestAccounts(List.of(), 5)).isEmpty();
    }
}
