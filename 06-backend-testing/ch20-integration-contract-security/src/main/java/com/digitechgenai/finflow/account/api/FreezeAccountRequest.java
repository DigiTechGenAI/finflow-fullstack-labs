package com.digitechgenai.finflow.account.api;

import com.digitechgenai.finflow.account.domain.FreezeReason;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Why, as a code, and which case it belongs to, as a reference such as "CASE-1042". No free-text
 * field: the audit trail keeps these values, and it must not keep personal data.
 */
public record FreezeAccountRequest(
        @NotNull FreezeReason reasonCode,
        @NotNull @Pattern(regexp = "[A-Z]{2,10}-[0-9]{1,10}", message = "must look like CASE-1042") String caseReference) {
}
