package com.digitechgenai.finflow.risk.client;

import java.util.UUID;

/**
 * Body sent to the risk-check service. The amount travels as a decimal string ("25.00"),
 * never as a JSON number, so no party in between can turn it into a binary floating-point value.
 */
public record RiskAssessmentRequest(
        UUID customerId,
        UUID sourceAccountId,
        UUID destinationAccountId,
        String amount,
        String currency,
        String reference) {
}
