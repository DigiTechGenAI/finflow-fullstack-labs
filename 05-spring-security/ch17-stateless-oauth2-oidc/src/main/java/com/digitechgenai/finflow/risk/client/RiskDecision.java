package com.digitechgenai.finflow.risk.client;

/**
 * The outcome of a risk check that the service answered.
 *
 * @param approved   whether the transfer may proceed
 * @param reasonCode the service's reason for a decline; for operators, never shown to customers
 */
public record RiskDecision(boolean approved, String reasonCode) {

    public static RiskDecision approve() {
        return new RiskDecision(true, null);
    }

    public static RiskDecision decline(String reasonCode) {
        return new RiskDecision(false, reasonCode == null ? "unspecified" : reasonCode);
    }
}
