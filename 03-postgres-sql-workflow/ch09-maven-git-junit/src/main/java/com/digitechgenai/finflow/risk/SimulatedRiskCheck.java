package com.digitechgenai.finflow.risk;

import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.TransferRequest;

import java.time.Duration;
import java.util.Objects;

/**
 * Educational simulation of Chapter 13's remote risk check: it waits for a fixed time, as a network call
 * would, and declines amounts of 5000.00 or more in any currency. It calls no service.
 */
public final class SimulatedRiskCheck implements RiskCheck {

    private final Duration latency;

    public SimulatedRiskCheck(Duration latency) {
        this.latency = Objects.requireNonNull(latency, "latency");
    }

    @Override
    public boolean approve(TransferRequest request) {
        try {
            Thread.sleep(latency);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Risk check interrupted", interrupted);
        }
        Money limit = Money.of("5000.00", request.amount().currency().getCurrencyCode());
        return request.amount().isLessThan(limit);
    }
}
