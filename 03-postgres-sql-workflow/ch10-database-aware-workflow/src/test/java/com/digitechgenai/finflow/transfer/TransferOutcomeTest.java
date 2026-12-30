package com.digitechgenai.finflow.transfer;

import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.ledger.application.InMemoryLedger;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferOutcome;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.stream.Stream;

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

    /** One row per kind of failure: the request, the outcome it must produce, and that outcome's HTTP status. */
    static Stream<Arguments> failures() {
        var insufficient = request(BEN_USD, ASHA_USD, "500.00", "USD");
        var mismatch = request(ASHA_USD, ASHA_EUR, "5.00", "USD");
        var missing = request(ASHA_USD, AccountId.newId(), "5.00", "USD");
        var zero = request(ASHA_USD, BEN_USD, "0.00", "USD");
        return Stream.of(
                Arguments.of("insufficient funds", insufficient, new TransferOutcome.Refused(insufficient, "insufficient-funds"), 422),
                Arguments.of("currency mismatch", mismatch, new TransferOutcome.Refused(mismatch, "currency-mismatch"), 422),
                Arguments.of("unknown account", missing, new TransferOutcome.NotFound(missing, "account-not-found"), 404),
                Arguments.of("zero amount", zero,
                        new TransferOutcome.Invalid(zero, "Transfer amount must be greater than zero"), 400));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failures")
    void eachKindOfFailureIsAValueNotAnException(String label, TransferRequest request, TransferOutcome expected,
                                                 int expectedStatus) {
        TransferOutcome outcome = ledger.attempt(request);

        assertThat(outcome).isEqualTo(expected);
        assertThat(httpStatus(outcome)).isEqualTo(expectedStatus);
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
