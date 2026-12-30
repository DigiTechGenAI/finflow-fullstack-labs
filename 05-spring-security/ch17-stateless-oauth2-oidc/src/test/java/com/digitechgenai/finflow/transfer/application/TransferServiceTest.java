package com.digitechgenai.finflow.transfer.application;

import com.digitechgenai.finflow.audit.application.AuditLog;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.digitechgenai.finflow.risk.client.RiskCheckClient;
import com.digitechgenai.finflow.risk.client.RiskCheckUnavailableException;
import com.digitechgenai.finflow.risk.client.RiskDecision;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferDeclinedException;
import com.digitechgenai.finflow.transfer.domain.TransferLimitExceededException;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Where the risk check sits in the flow, and which outcome each path records. Mocks only:
 * the questions here are about order, not about the database.
 */
@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final UUID CALLER = UUID.randomUUID();
    private static final UUID SOURCE = UUID.randomUUID();
    private static final UUID DESTINATION = UUID.randomUUID();
    private static final TransferCommand COMMAND = new TransferCommand(CALLER, IdempotencyKey.of("key-0000001"),
            SOURCE, DESTINATION, Money.of("25.00", "USD"), "Rent");

    @Mock
    TransferProcessor processor;

    @Mock
    TransferRepository transfers;

    @Mock
    RiskCheckClient riskCheck;

    @Mock
    AuditLog audit;

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private TransferService service;

    @BeforeEach
    void createService() {
        ObservationRegistry observations = ObservationRegistry.create();
        observations.observationConfig().observationHandler(new DefaultMeterObservationHandler(meters));
        service = new TransferService(processor, transfers, riskCheck, observations, audit);
    }

    private long transfersWithOutcome(String outcome) {
        var timer = meters.find("finflow.transfers").tag("outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    private static TransferResult completed(boolean replayed) {
        Transfer transfer = Transfer.completed(CALLER, COMMAND.idempotencyKey(), COMMAND.fingerprint(), SOURCE,
                DESTINATION, COMMAND.amount(), "Rent", Instant.parse("2026-12-09T09:00:00Z"));
        return new TransferResult(transfer, replayed);
    }

    @Test
    void approvedTransferRunsTheTransactionAfterTheRiskCheck() {
        when(processor.findEarlierResult(COMMAND)).thenReturn(Optional.empty());
        when(riskCheck.assess(any())).thenReturn(RiskDecision.approve());
        when(processor.execute(COMMAND)).thenReturn(completed(false));

        assertThat(service.createTransfer(COMMAND).replayed()).isFalse();
        assertThat(transfersWithOutcome("created")).isEqualTo(1);
    }

    @Test
    void aReplayNeverCallsTheRiskCheck() {
        when(processor.findEarlierResult(COMMAND)).thenReturn(Optional.of(completed(true)));

        assertThat(service.createTransfer(COMMAND).replayed()).isTrue();
        verifyNoInteractions(riskCheck);
        verify(processor, never()).execute(any());
        assertThat(transfersWithOutcome("replayed")).isEqualTo(1);
    }

    @Test
    void aTransferOverTheLimitNeverReachesTheRiskCheck() {
        when(processor.findEarlierResult(COMMAND)).thenReturn(Optional.empty());
        doThrow(new TransferLimitExceededException(COMMAND.amount(), new BigDecimal("10.00")))
                .when(processor).checkPreconditions(COMMAND);

        assertThatThrownBy(() -> service.createTransfer(COMMAND)).isInstanceOf(TransferLimitExceededException.class);
        verifyNoInteractions(riskCheck);
        assertThat(transfersWithOutcome("rejected")).isEqualTo(1);
    }

    @Test
    void aDeclineStopsBeforeTheTransaction() {
        when(processor.findEarlierResult(COMMAND)).thenReturn(Optional.empty());
        when(riskCheck.assess(any())).thenReturn(RiskDecision.decline("velocity-rule-7"));

        assertThatThrownBy(() -> service.createTransfer(COMMAND))
                .isInstanceOf(TransferDeclinedException.class)
                .extracting(ex -> ((TransferDeclinedException) ex).reasonCode()).isEqualTo("velocity-rule-7");
        verify(processor, never()).execute(any());
        assertThat(transfersWithOutcome("declined")).isEqualTo(1);
    }

    @Test
    void anUnavailableRiskCheckStopsBeforeTheTransaction() {
        when(processor.findEarlierResult(COMMAND)).thenReturn(Optional.empty());
        when(riskCheck.assess(any())).thenThrow(new RiskCheckUnavailableException("The risk check did not answer", null));

        assertThatThrownBy(() -> service.createTransfer(COMMAND)).isInstanceOf(RiskCheckUnavailableException.class);
        verify(processor, never()).execute(any());
        assertThat(transfersWithOutcome("risk_unavailable")).isEqualTo(1);
    }
}
