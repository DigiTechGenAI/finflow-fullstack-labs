package com.digitechgenai.finflow.bff;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param apiBaseUrl            root URL of the FinFlow API
 * @param postLogoutRedirectUri where Keycloak sends the browser after logout; {@code {baseUrl}} is this server
 */
@ConfigurationProperties("finflow.bff")
public record BffProperties(URI apiBaseUrl, String postLogoutRedirectUri) {
}
