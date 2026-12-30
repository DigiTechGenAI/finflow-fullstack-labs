package com.digitechgenai.finflow.transfer.application;

import java.util.Map;

import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.account.application.AccountService;
import com.digitechgenai.finflow.account.application.AccountService.TransferParties;
import com.digitechgenai.finflow.ledger.application.LedgerService;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.CurrencyNotSupportedException;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKeyReusedException;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.domain.TransferLimitExceededException;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Executes one transfer inside one database transaction. Kept separate from
 * {@link TransferService} so that the service can observe a failed commit from outside
 * the transaction (a method calling itself would bypass the transactional proxy).
 */
@Component
class TransferProcessor {

    private final TransferRepository transfers;
    private final AccountService accountService;
    private final LedgerService ledgerService;
    private final TransferPolicyProperties policy;
    private final Clock clock;
    private final ObservationRegistry observations;
    private final AuditLog audit;

    TransferProcessor(TransferRepository transfers, AccountService accountService, LedgerService ledgerService,
            TransferPolicyProperties policy, Clock clock, ObservationRegistry observations, AuditLog audit) {
        this.audit = audit;
        this.observations = observations;
        this.transfers = transfers;
        this.accountService = accountService;
        this.ledgerService = ledgerService;
        this.policy = policy;
        this.clock = clock;
    }

    @Transactional
    public TransferResult execute(TransferCommand command) {
        String fingerprint = command.fingerprint();

        // 1. Fast path: this exact request was already completed.
        Optional<TransferResult> earlier = findEarlierResult(command, fingerprint);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        // 2. Business limit (Chapter 11 policy). Checked after the replay lookup, so a transfer that
        //    completed under an earlier, higher limit still replays instead of failing.
        requireWithinLimit(command.amount());

        // 3. Ownership check before taking any lock, so callers cannot lock other people's accounts.
        accountService.requireOwnership(command.sourceAccountId(), command.initiatedBy());

        // 4. Lock both accounts (ascending ID order). Concurrent requests for the same
        //    source account queue here until this transaction commits or rolls back.
        //    Observed: the timer finflow.account.lock is the lock-wait metric, and the span shows
        //    the wait inside the request's trace.
        TransferParties parties = Observation.createNotStarted("finflow.account.lock", observations)
                .contextualName("lock accounts")
                .observe(() -> accountService.lockForTransfer(
                        command.sourceAccountId(), command.destinationAccountId()));

        // 5. Re-check after acquiring the lock: a duplicate that was waiting on the same
        //    lock now sees the transfer committed by the request that went first.
        earlier = findEarlierResult(command, fingerprint);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        // 6. Apply the business rules and move the money.
        parties.source().debit(command.amount());
        parties.destination().credit(command.amount());

        // PostgreSQL timestamptz stores microseconds. Truncate here so the first response and
        // every replayed response (read back from the database) are identical.
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Transfer transfer = transfers.saveAndFlush(Transfer.completed(
                command.initiatedBy(), command.idempotencyKey(), fingerprint,
                command.sourceAccountId(), command.destinationAccountId(),
                command.amount(), command.reference(), now));

        ledgerService.recordTransfer(transfer.id(), command.sourceAccountId(), command.destinationAccountId(),
                command.amount(), now);
        // Same transaction as the money movement: the record exists if and only if the transfer does
        // (Chapter 16). Amount and currency are not personal data; the reference is free
        // text typed by the customer and stays out.
        audit.recordInCurrentTransaction(AuditAction.TRANSFER_COMPLETED, AuditTarget.TRANSFER, transfer.id(),
                AuditOutcome.SUCCEEDED, Map.of("amount", command.amount().toPlainString(),
                        "currency", command.amount().currency().getCurrencyCode()));

        return new TransferResult(transfer, false);
    }

    /**
     * Checks that need no lock (limit, ownership), run before the risk check so that a request
     * FinFlow would reject anyway costs no remote call. {@link #execute} repeats them: the limit
     * may change in between, and the transaction must not trust an earlier read.
     */
    @Transactional(readOnly = true)
    public void checkPreconditions(TransferCommand command) {
        requireWithinLimit(command.amount());
        accountService.requireOwnership(command.sourceAccountId(), command.initiatedBy());
    }

    private void requireWithinLimit(Money amount) {
        String currency = amount.currency().getCurrencyCode();
        BigDecimal limit = policy.maxSingleAmountFor(currency)
                .orElseThrow(() -> new CurrencyNotSupportedException(currency));
        if (amount.amount().compareTo(limit) > 0) {
            throw new TransferLimitExceededException(amount, limit);
        }
    }

    @Transactional(readOnly = true)
    public Optional<TransferResult> findEarlierResult(TransferCommand command) {
        return findEarlierResult(command, command.fingerprint());
    }

    private Optional<TransferResult> findEarlierResult(TransferCommand command, String fingerprint) {
        return transfers.findByInitiatedByAndIdempotencyKey(command.initiatedBy(), command.idempotencyKey().value())
                .map(existing -> {
                    if (!existing.hasFingerprint(fingerprint)) {
                        throw new IdempotencyKeyReusedException(command.idempotencyKey());
                    }
                    return new TransferResult(existing, true);
                });
    }
}
