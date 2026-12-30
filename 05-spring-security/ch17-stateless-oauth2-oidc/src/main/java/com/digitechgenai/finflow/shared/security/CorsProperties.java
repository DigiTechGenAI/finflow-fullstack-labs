package com.digitechgenai.finflow.shared.security;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Which browser origins may call the API from JavaScript (Chapter 17).
 *
 * <p>An origin is scheme, host and port, nothing else: {@code https://app.finflow.example}. The list is
 * exact. Wildcards are refused at start-up, because "any origin" is a decision for a public API, not
 * for a bank's own web app, and it should never happen by accident in a configuration file.
 *
 * @param allowedOrigins origins allowed to read API responses; empty means no cross-origin access
 * @param maxAge         how long a browser may cache a preflight answer
 */
@ConfigurationProperties("finflow.cors")
public record CorsProperties(
        @DefaultValue List<String> allowedOrigins,
        @DefaultValue("1h") Duration maxAge) {

    public CorsProperties {
        allowedOrigins = List.copyOf(allowedOrigins);
        for (String origin : allowedOrigins) {
            if (!isExactOrigin(origin)) {
                throw new IllegalArgumentException("finflow.cors.allowed-origins: '" + origin
                        + "' is not an exact origin such as https://app.example.com (no wildcard, path or trailing slash)");
            }
        }
    }

    private static boolean isExactOrigin(String origin) {
        if (origin.contains("*")) {
            return false;
        }
        try {
            URI uri = new URI(origin);
            return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
                    && uri.getHost() != null
                    && uri.getRawPath().isEmpty() && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getRawUserInfo() == null;
        } catch (Exception ex) {
            return false;
        }
    }
}
