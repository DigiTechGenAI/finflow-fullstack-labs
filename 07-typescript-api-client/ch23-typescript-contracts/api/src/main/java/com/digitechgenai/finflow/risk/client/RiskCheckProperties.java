package com.digitechgenai.finflow.risk.client;

import java.net.URI;
import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Connection settings for the external risk-check service (client built in Chapter 14).
 *
 * @param baseUrl        root URL of the risk-check service
 * @param connectTimeout maximum time to open a connection
 * @param readTimeout    maximum time to wait for a response
 * @param apiKey         credential sent to the service; supplied per environment, never committed
 */
@ConfigurationProperties("finflow.risk-check")
@Validated
public record RiskCheckProperties(
        @NotNull URI baseUrl,
        @DefaultValue("1s") Duration connectTimeout,
        @DefaultValue("2s") Duration readTimeout,
        @NotBlank String apiKey) {

    /** Never let the generated record toString() print the secret into a log. */
    @Override
    public String toString() {
        return "RiskCheckProperties[baseUrl=%s, connectTimeout=%s, readTimeout=%s, apiKey=%s]"
                .formatted(baseUrl, connectTimeout, readTimeout, apiKey == null ? null : "******");
    }
}
