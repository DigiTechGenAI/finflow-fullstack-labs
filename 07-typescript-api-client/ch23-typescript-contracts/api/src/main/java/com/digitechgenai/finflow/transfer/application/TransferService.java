package com.digitechgenai.finflow.transfer.application;

import java.util.Map;

import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;

import java.util.Optional;
import java.util.UUID;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.risk.client.RiskAssessmentRequest;
import com.digitechgenai.finflow.risk.client.RiskCheckClient;
import com.digitechgenai.finflow.risk.client.RiskCheckUnavailableException;
import com.digitechgenai.finflow.risk.client.RiskDecision;
import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;
import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferDeclinedException;
import com.digitechgenai.finflow.transfer.domain.TransferNotFoundException;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Application entry point for transfers. Deliberately NOT transactional at class level:
 * the risk check must run outside any transaction, and {@link #createTransfer} must be able
 * to react after the processor's transaction has failed.
 */
@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final TransferProcessor processor;
    private final TransferRepository transfers;
    private final RiskCheckClient riskCheck;
    private final ObservationRegistry observations;
    private final AuditLog audit;

    TransferService(TransferProcessor processor, TransferRepository transfers, RiskCheckClient riskCheck,
            ObservationRegistry observations, AuditLog audit) {
        this.audit = audit;
        this.processor = processor;
        this.transfers = transfers;
        this.riskCheck = riskCheck;
        this.observations = observations;
    }

    public TransferResult createTransfer(TransferCommand command) {
        // One observation = one timer (finflow.transfers, tagged by outcome) + one span in the trace.
        Observation observation = Observation.createNotStarted("finflow.transfers", observations)
                .contextualName("create transfer")
                .lowCardinalityKeyValue("currency", command.amount().currency().getCurrencyCode());
        return observation.observe(() -> {
            try {
                TransferResult result = create(command);
                observation.lowCardinalityKeyValue("outcome", result.replayed() ? "replayed" : "created");
                log.atInfo()
                        .addKeyValue("transferId", result.transfer().id())
                        .addKeyValue("replayed", result.replayed())
                        .log(result.replayed() ? "Transfer replayed" : "Transfer completed");
                return result;
            } catch (RuntimeException ex) {
                observation.lowCardinalityKeyValue("outcome", outcomeOf(ex));
                throw ex;
            }
        });
    }

    private TransferResult create(TransferCommand command) {
        // 1. A replay never calls the risk check: the transfer already happened.
        Optional<TransferResult> earlier = processor.findEarlierResult(command);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        // 2. Cheap local checks first (limit, ownership), so a request we would reject anyway
        //    costs no remote call and tells the risk service nothing about other people's accounts.
        processor.checkPreconditions(command);

        // 3. Remote call: no transaction open, no row locked, no connection held.
        assessRisk(command);

        // 4. The Chapter 13 transaction, unchanged. It repeats the checks under the lock.
        try {
            return processor.execute(command);
        } catch (DataIntegrityViolationException ex) {
            // Last line of defence: the unique constraint (initiated_by, idempotency_key) rejected
            // a concurrent duplicate that the lock did not serialise (e.g. same key, different source
            // account). The first request has committed, so look its result up in a new transaction.
            log.info("Idempotency race resolved by unique constraint for key {}", command.idempotencyKey().value());
            return processor.findEarlierResult(command).orElseThrow(() -> ex);
        }
    }

    private void assessRisk(TransferCommand command) {
        RiskDecision decision = riskCheck.assess(new RiskAssessmentRequest(
                command.initiatedBy(), command.sourceAccountId(), command.destinationAccountId(),
                command.amount().toPlainString(), command.amount().currency().getCurrencyCode(),
                command.reference()));
        if (!decision.approved()) {
            log.atInfo().addKeyValue("reasonCode", decision.reasonCode()).log("Transfer declined by risk check");
            throw new TransferDeclinedException(decision.reasonCode());
        }
    }

    /** Low-cardinality outcome tag: a handful of fixed values, never an ID or a message. */
    static String outcomeOf(RuntimeException ex) {
        return switch (ex) {
            case TransferDeclinedException declined -> "declined";
            case RiskCheckUnavailableException unavailable -> "risk_unavailable";
            case BusinessRuleViolationException rule -> "rejected";
            case ResourceNotFoundException notFound -> "rejected";
            default -> "failed";
        };
    }

    /**
     * Ownership is part of the query itself (Chapter 13): another customer's transfer is simply not
     * found. The price of that simplicity: the audit record cannot say which of the two it was.
     */
    @Transactional(readOnly = true)
    public Transfer getTransfer(UUID transferId, UUID callerId) {
        return transfers.findByIdAndInitiatedBy(transferId, callerId).orElseThrow(() -> {
            audit.record(AuditAction.TRANSFER_VIEWED, AuditTarget.TRANSFER, transferId, AuditOutcome.DENIED,
                    Map.of("role", "CUSTOMER", "reason", "NOT_FOUND_OR_NOT_OWNER"));
            return new TransferNotFoundException(transferId);
        });
    }
}
