package com.digitechgenai.finflow.transfer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.micrometer.observation.ObservationRegistry;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.digitechgenai.finflow.account.application.AccountService;
import com.digitechgenai.finflow.account.application.AccountService.TransferParties;
import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;
import com.digitechgenai.finflow.ledger.application.LedgerService;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.CurrencyNotSupportedException;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKeyReusedException;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferLimitExceededException;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Unit tests for the order of checks in {@link TransferProcessor} and, since Chapter 18, for
 * scenario 1 (duplicate transfer prevention) at service level. No database: the collaborators are
 * mocks, and many tests assert which of them are never touched.
 */
@ExtendWith(MockitoExtension.class)
class TransferProcessorTest {

    // Chapter 18: fixed values instead of UUID.randomUUID(), so a failure prints the same IDs every run.
    private static final UUID CALLER = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID SOURCE = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID DESTINATION = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");
    private static final IdempotencyKey KEY = IdempotencyKey.of("key-0000001");
    /** Nanoseconds on purpose: PostgreSQL keeps microseconds, so the processor must truncate. */
    private static final Instant NOW = Instant.parse("2026-12-08T10:15:30.123456789Z");

    @Mock
    TransferRepository transfers;

    @Mock
    AccountService accountService;

    @Mock
    LedgerService ledgerService;

    @Mock
    AuditLog audit;

    private TransferProcessor processorWithUsdLimit(String limit) {
        var policy = new TransferPolicyProperties(Map.of("USD", new BigDecimal(limit)), Duration.ofHours(24));
        return new TransferProcessor(transfers, accountService, ledgerService, policy,
                Clock.fixed(NOW, ZoneOffset.UTC), ObservationRegistry.NOOP, audit);
    }

    private static TransferCommand command(String amount) {
        return command(Money.of(amount, "USD"));
    }

    private static TransferCommand command(Money amount) {
        return new TransferCommand(CALLER, KEY, SOURCE, DESTINATION, amount, null);
    }

    private static Transfer completedEarlier(TransferCommand command) {
        return Transfer.completed(CALLER, KEY, command.fingerprint(), SOURCE, DESTINATION,
                command.amount(), null, Instant.parse("2026-12-01T09:00:00Z"));
    }

    @Test
    void aTransferAboveTheLimitNeverReachesTheAccounts() {
        var command = command("500.00");
        when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> processorWithUsdLimit("100.00").execute(command))
                .isInstanceOf(TransferLimitExceededException.class)
                .hasMessage("The amount USD 500.00 exceeds the single-transfer limit of USD 100.00.");
        verifyNoInteractions(accountService, ledgerService);
    }

    @Test
    void aCompletedTransferStillReplaysAfterTheLimitIsLowered() {
        var command = command("500.00");
        var completed = completedEarlier(command);
        when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value())).thenReturn(Optional.of(completed));

        TransferResult result = processorWithUsdLimit("100.00").execute(command);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transfer()).isSameAs(completed);
        verifyNoInteractions(accountService, ledgerService);
    }

    @Test
    void aCurrencyWithoutALimitIsNotSupported() {
        var command = command(Money.of("10.00", "EUR"));   // the policy below only knows USD
        when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> processorWithUsdLimit("100.00").execute(command))
                .isInstanceOf(CurrencyNotSupportedException.class);
        verifyNoInteractions(accountService, ledgerService);
    }

    /** Found by mutation testing (PIT): no test sent an amount exactly at the limit. */
    @Test
    void anAmountExactlyAtTheLimitIsAllowed() {
        var command = command("100.00");

        processorWithUsdLimit("100.00").checkPreconditions(command);

        verify(accountService).requireOwnership(SOURCE, CALLER);
    }

    @Test
    void thePreconditionsCheckTheLimitBeforeTheOwnership() {
        assertThatThrownBy(() -> processorWithUsdLimit("100.00").checkPreconditions(command("100.01")))
                .isInstanceOf(TransferLimitExceededException.class);
        verifyNoInteractions(accountService);
    }

    /** Scenario 1: the same request, sent again, must never move money twice. */
    @Nested
    class DuplicateTransferPrevention {

        private final Account source = new Account(SOURCE, CALLER, "FF-0001", Money.of("100.00", "USD"),
                AccountStatus.ACTIVE);
        private final Account destination = new Account(DESTINATION, CALLER, "FF-0002", Money.of("0.00", "USD"),
                AccountStatus.ACTIVE);

        @Test
        void theFirstRequestMovesTheMoneyOnceInTheRightOrder() {
            var command = command("25.00");
            when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value())).thenReturn(Optional.empty());
            when(accountService.lockForTransfer(SOURCE, DESTINATION)).thenReturn(new TransferParties(source, destination));
            when(transfers.saveAndFlush(any(Transfer.class))).thenAnswer(invocation -> invocation.getArgument(0));

            TransferResult result = processorWithUsdLimit("1000.00").execute(command);

            assertThat(result.replayed()).isFalse();
            assertThat(source.balance()).isEqualTo(Money.of("75.00", "USD"));
            assertThat(destination.balance()).isEqualTo(Money.of("25.00", "USD"));

            ArgumentCaptor<Transfer> saved = ArgumentCaptor.forClass(Transfer.class);
            InOrder order = inOrder(transfers, accountService, ledgerService, audit);
            order.verify(transfers).findByInitiatedByAndIdempotencyKey(CALLER, KEY.value());
            order.verify(accountService).requireOwnership(SOURCE, CALLER);
            order.verify(accountService).lockForTransfer(SOURCE, DESTINATION);
            order.verify(transfers).findByInitiatedByAndIdempotencyKey(CALLER, KEY.value()); // re-check under the lock
            order.verify(transfers).saveAndFlush(saved.capture());
            // The ID is assigned by the database, so it is null here: there is no database.
            order.verify(ledgerService).recordTransfer(isNull(), eq(SOURCE), eq(DESTINATION),
                    eq(Money.of("25.00", "USD")), eq(Instant.parse("2026-12-08T10:15:30.123456Z")));
            order.verify(audit).recordInCurrentTransaction(eq(AuditAction.TRANSFER_COMPLETED), eq(AuditTarget.TRANSFER),
                    isNull(), eq(AuditOutcome.SUCCEEDED), eq(Map.of("amount", "25.00", "currency", "USD")));

            assertThat(saved.getValue().hasFingerprint(command.fingerprint())).isTrue();
            assertThat(saved.getValue().createdAt()).isEqualTo(Instant.parse("2026-12-08T10:15:30.123456Z"));
        }

        @Test
        void theSameRequestAgainIsAReplayAndTakesNoLock() {
            var command = command("25.00");
            when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value()))
                    .thenReturn(Optional.of(completedEarlier(command)));

            TransferResult result = processorWithUsdLimit("1000.00").execute(command);

            assertThat(result.replayed()).isTrue();
            verifyNoInteractions(accountService, ledgerService, audit);
            verify(transfers, never()).saveAndFlush(any());
        }

        @Test
        void theSameRequestWithTheAmountWrittenDifferentlyIsStillAReplay() {
            var earlier = completedEarlier(command("25"));
            when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value())).thenReturn(Optional.of(earlier));

            assertThat(processorWithUsdLimit("1000.00").execute(command("25.00")).replayed()).isTrue();
        }

        @Test
        void theSameKeyWithADifferentRequestIsRefused() {
            when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value()))
                    .thenReturn(Optional.of(completedEarlier(command("25.00"))));

            assertThatThrownBy(() -> processorWithUsdLimit("1000.00").execute(command("26.00")))
                    .isInstanceOf(IdempotencyKeyReusedException.class);
            verifyNoInteractions(accountService, ledgerService, audit);
            verify(transfers, never()).saveAndFlush(any());
        }

        @Test
        void aDuplicateThatWaitedForTheLockFindsTheFirstTransferAndMovesNothing() {
            var command = command("25.00");
            // Before the lock: nothing yet. After the lock: the request that went first has committed.
            when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value()))
                    .thenReturn(Optional.empty(), Optional.of(completedEarlier(command)));
            when(accountService.lockForTransfer(SOURCE, DESTINATION)).thenReturn(new TransferParties(source, destination));

            TransferResult result = processorWithUsdLimit("1000.00").execute(command);

            assertThat(result.replayed()).isTrue();
            assertThat(source.balance()).isEqualTo(Money.of("100.00", "USD"));
            assertThat(destination.balance()).isEqualTo(Money.of("0.00", "USD"));
            verify(transfers, never()).saveAndFlush(any());
            verifyNoInteractions(ledgerService, audit);
        }
    }
}
