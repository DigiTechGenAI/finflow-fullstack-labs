package com.digitechgenai.finflow.transfer.application;

import com.digitechgenai.finflow.audit.application.AuditLog;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.digitechgenai.finflow.account.application.AccountService;
import com.digitechgenai.finflow.ledger.application.LedgerService;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferLimitExceededException;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Unit tests for the order of checks in {@link TransferProcessor}. No database: the
 * collaborators are mocks, and the tests assert which of them are never touched.
 */
@ExtendWith(MockitoExtension.class)
class TransferProcessorTest {

    private static final UUID CALLER = UUID.randomUUID();
    private static final UUID SOURCE = UUID.randomUUID();
    private static final UUID DESTINATION = UUID.randomUUID();
    private static final IdempotencyKey KEY = IdempotencyKey.of("key-0000001");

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
                Clock.fixed(Instant.parse("2026-12-08T10:15:30Z"), ZoneOffset.UTC), ObservationRegistry.NOOP, audit);
    }

    private static TransferCommand command(String amount) {
        return new TransferCommand(CALLER, KEY, SOURCE, DESTINATION, Money.of(amount, "USD"), null);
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
        var completed = Transfer.completed(CALLER, KEY, command.fingerprint(), SOURCE, DESTINATION,
                command.amount(), null, Instant.parse("2026-12-01T09:00:00Z"));
        when(transfers.findByInitiatedByAndIdempotencyKey(CALLER, KEY.value())).thenReturn(Optional.of(completed));

        TransferResult result = processorWithUsdLimit("100.00").execute(command);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transfer()).isSameAs(completed);
        verifyNoInteractions(accountService, ledgerService);
    }
}
