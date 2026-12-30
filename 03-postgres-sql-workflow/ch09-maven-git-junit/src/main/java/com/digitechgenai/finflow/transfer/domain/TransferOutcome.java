package com.digitechgenai.finflow.transfer.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What happened to one transfer attempt. Sealed: these four records are the only outcomes, so a
 * {@code switch} over them without {@code default} is checked by the compiler for completeness.
 * Programming errors are not outcomes; they are still thrown.
 */
public sealed interface TransferOutcome
        permits TransferOutcome.Completed, TransferOutcome.Refused, TransferOutcome.NotFound, TransferOutcome.Invalid {

    TransferRequest request();

    /** The money moved. */
    record Completed(TransferRequest request, UUID transferId, Instant at) implements TransferOutcome {
        public Completed {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(transferId, "transferId");
            Objects.requireNonNull(at, "at");
        }
    }

    /** A business rule did not allow it; {@code code} is the rule's stable code, e.g. insufficient-funds. */
    record Refused(TransferRequest request, String code) implements TransferOutcome {
        public Refused {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(code, "code");
        }
    }

    /** An account in the request does not exist (or, in the API, is not the caller's). */
    record NotFound(TransferRequest request, String code) implements TransferOutcome {
        public NotFound {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(code, "code");
        }
    }

    /** The request itself is not valid, for example a zero amount. */
    record Invalid(TransferRequest request, String message) implements TransferOutcome {
        public Invalid {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(message, "message");
        }
    }
}
