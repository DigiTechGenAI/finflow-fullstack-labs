package com.digitechgenai.finflow.bff;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/** The BFF is a confidential client: without its secret it refuses to start, instead of failing at the first login. */
class ClientSecretRequiredTest {

    @Test
    void aMissingSecretStopsTheStart() {
        assertThatThrownBy(() -> BffSecurityConfiguration.requireClientSecret(registrationWithSecret("")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FINFLOW_BFF_CLIENT_SECRET");
    }

    @Test
    void aSecretIsEnough() {
        assertThatCode(() -> BffSecurityConfiguration.requireClientSecret(registrationWithSecret("from-the-environment")))
                .doesNotThrowAnyException();
    }

    private static InMemoryClientRegistrationRepository registrationWithSecret(String secret) {
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("keycloak")
                .clientId("finflow-bff")
                .clientSecret(secret)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("http://idp.test/auth")
                .tokenUri("http://idp.test/token")
                .build());
    }
}
