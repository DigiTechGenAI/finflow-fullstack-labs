package com.digitechgenai.finflow.transfer.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Business limits for transfers, bound from {@code finflow.transfers.*}.
 *
 * @param maxSingleAmount         largest amount allowed in one transfer, per ISO 4217 currency code
 * @param idempotencyKeyRetention how long a completed transfer stays replayable by its key
 */
@ConfigurationProperties("finflow.transfers")
@Validated
public record TransferPolicyProperties(
        @NotEmpty
        Map<@Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as USD") String,
            @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal> maxSingleAmount,
        @DefaultValue("24h") Duration idempotencyKeyRetention) {

    public TransferPolicyProperties {
        maxSingleAmount = normaliseKeys(maxSingleAmount);
    }

    private static Map<String, BigDecimal> normaliseKeys(Map<String, BigDecimal> source) {
        if (source == null) {
            return Map.of();
        }
        var sorted = new TreeMap<String, BigDecimal>();
        source.forEach((code, amount) -> sorted.put(code.toUpperCase(Locale.ROOT), amount));
        return Collections.unmodifiableMap(sorted);
    }

    /** The single-transfer limit for an ISO 4217 code, or empty if FinFlow does not transfer in that currency. */
    public Optional<BigDecimal> maxSingleAmountFor(String currencyCode) {
        return Optional.ofNullable(maxSingleAmount.get(currencyCode));
    }
}
