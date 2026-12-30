package com.digitechgenai.finflow.transfer.application;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferNotFoundException;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Application entry point for transfers. Deliberately NOT transactional at class level:
 * {@link #createTransfer} must be able to react after the processor's transaction has failed.
 */
@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final TransferProcessor processor;
    private final TransferRepository transfers;

    TransferService(TransferProcessor processor, TransferRepository transfers) {
        this.processor = processor;
        this.transfers = transfers;
    }

    public TransferResult createTransfer(TransferCommand command) {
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

    @Transactional(readOnly = true)
    public Transfer getTransfer(UUID transferId, UUID callerId) {
        return transfers.findByIdAndInitiatedBy(transferId, callerId)
                .orElseThrow(() -> new TransferNotFoundException(transferId));
    }
}
