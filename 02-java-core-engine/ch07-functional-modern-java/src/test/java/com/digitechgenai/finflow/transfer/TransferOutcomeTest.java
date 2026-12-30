package com.digitechgenai.finflow.transfer;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ASHA_EUR;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ASHA_USD;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.BEN_USD;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.NOW;
import static com.digitechgenai.finflow.ledger.InMemoryLedgerTest.ledgerWithThreeAccounts;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class TransferOutcomeTest {

    private InMemoryLedger ledger;

    private static TransferRequest request(AccountId from, AccountId to, String amount, String currency) {
        return new TransferRequest(from, to, Money.of(amount, currency));
    }

    /** The kind of HTTP answer each outcome gets in Chapter 13. No default: a new outcome must be decided here. */
    private static int httpStatus(TransferOutcome outcome) {
        return switch (outcome) {
            case TransferOutcome.Completed completed -> 201;
            case TransferOutcome.Refused refused -> 422;
            case TransferOutcome.NotFound notFound -> 404;
            case TransferOutcome.Invalid invalid -> 400;
        };
    }

    @BeforeEach
    void setUp() {
        ledger = ledgerWithThreeAccounts();
    }

    @Test
    void aCompletedTransferCarriesItsIdAndTime() {
        var request = request(ASHA_USD, BEN_USD, "25.00", "USD");
        TransferOutcome outcome = ledger.attempt(request);

        assertThat(outcome).isInstanceOf(TransferOutcome.Completed.class);
        if (outcome instanceof TransferOutcome.Completed(var made, var transferId, var at)) {
            assertThat(made).isEqualTo(request);
            assertThat(at).isEqualTo(NOW);
            assertThat(ledger.entries()).allSatisfy(entry -> assertThat(entry.transferId()).isEqualTo(transferId));
        }
        assertThat(httpStatus(outcome)).isEqualTo(201);
    }

    @Test
    void eachKindOfFailureIsAValueNotAnException() {
        var insufficient = ledger.attempt(request(BEN_USD, ASHA_USD, "500.00", "USD"));
        var mismatch = ledger.attempt(request(ASHA_USD, ASHA_EUR, "5.00", "USD"));
        var missing = ledger.attempt(request(ASHA_USD, AccountId.newId(), "5.00", "USD"));
        var zero = ledger.attempt(request(ASHA_USD, BEN_USD, "0.00", "USD"));

        assertThat(insufficient).isEqualTo(new TransferOutcome.Refused(insufficient.request(), "insufficient-funds"));
        assertThat(mismatch).isEqualTo(new TransferOutcome.Refused(mismatch.request(), "currency-mismatch"));
        assertThat(missing).isEqualTo(new TransferOutcome.NotFound(missing.request(), "account-not-found"));
        assertThat(zero).isEqualTo(new TransferOutcome.Invalid(zero.request(), "Transfer amount must be greater than zero"));
        assertThat(Arrays.asList(httpStatus(insufficient), httpStatus(missing), httpStatus(zero)))
                .containsExactly(422, 404, 400);
        assertThat(ledger.entries()).isEmpty();
    }

    @Test
    void theJournalRecordsEveryAttemptInOrderAsASnapshot() {
        ledger.attempt(request(ASHA_USD, BEN_USD, "1.00", "USD"));
        ledger.attempt(request(ASHA_USD, ASHA_USD, "1.00", "USD"));
        var journal = ledger.journal();
        ledger.attempt(request(ASHA_USD, BEN_USD, "2.00", "USD"));

        assertThat(journal).hasSize(2);
        assertThat(journal.get(0)).isInstanceOf(TransferOutcome.Completed.class);
        assertThat(journal.get(1)).isEqualTo(new TransferOutcome.Refused(journal.get(1).request(), "same-account-transfer"));
        assertThat(ledger.journal()).hasSize(3);
    }

    @Test
    void aProgrammingErrorIsStillThrown() {
        assertThatNullPointerException().isThrownBy(() -> ledger.attempt(null)).withMessage("request");
        assertThat(ledger.journal()).isEmpty();
    }

    @Test
    void theSealedTypeHasExactlyFourRecordCases() {
        assertThat(TransferOutcome.class.isSealed()).isTrue();
        assertThat(Arrays.stream(TransferOutcome.class.getPermittedSubclasses()).map(Class::getSimpleName))
                .containsExactly("Completed", "Refused", "NotFound", "Invalid");
        assertThat(TransferOutcome.class.getPermittedSubclasses()).allSatisfy(type -> assertThat(type.isRecord()).isTrue());
    }
}
