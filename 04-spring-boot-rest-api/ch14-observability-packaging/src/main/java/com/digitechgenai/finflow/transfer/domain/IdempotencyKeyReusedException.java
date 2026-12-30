package com.digitechgenai.finflow.transfer.domain;

import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

/** The same key was sent with a different request body. Mapped to HTTP 422. */
public class IdempotencyKeyReusedException extends BusinessRuleViolationException {

    public IdempotencyKeyReusedException(IdempotencyKey key) {
        super("idempotency-key-reused",
                "Idempotency-Key '" + key.value() + "' was already used for a different transfer request.");
    }
}
