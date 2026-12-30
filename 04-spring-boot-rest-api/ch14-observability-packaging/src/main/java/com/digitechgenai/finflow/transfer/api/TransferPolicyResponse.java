package com.digitechgenai.finflow.transfer.api;

import java.util.List;

import com.digitechgenai.finflow.transfer.application.TransferPolicyProperties;

/**
 * Public view of the transfer policy. Amounts are strings so that no client parses money as a float.
 */
public record TransferPolicyResponse(List<CurrencyLimit> limits, String idempotencyKeyRetention) {

    public record CurrencyLimit(String currency, String maxSingleAmount) {
    }

    static TransferPolicyResponse from(TransferPolicyProperties policy) {
        var limits = policy.maxSingleAmount().entrySet().stream()
                .map(e -> new CurrencyLimit(e.getKey(), e.getValue().toPlainString()))
                .toList();
        return new TransferPolicyResponse(limits, policy.idempotencyKeyRetention().toString());
    }
}
