package com.digitechgenai.finflow.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * FinFlow stores no passwords: Keycloak does. Systems that do keep local users (an admin console,
 * a legacy import) should store them like this. These tests record what Spring Security 7.2 does.
 */
class PasswordEncodingLearningTest {

    private final PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

    @Test
    void newHashesUseBcryptAndSayWhichAlgorithmTheyUse() {
        String hash = encoder.encode("correct horse battery staple");

        assertThat(hash).startsWith("{bcrypt}$2a$10$");   // algorithm id, bcrypt version, cost factor 10
        assertThat(encoder.matches("correct horse battery staple", hash)).isTrue();
        assertThat(encoder.matches("Correct horse battery staple", hash)).isFalse();
    }

    @Test
    void theSamePasswordNeverProducesTheSameHash() {
        // A random salt per hash: equal passwords cannot be spotted, and precomputed tables are useless.
        assertThat(encoder.encode("same-password")).isNotEqualTo(encoder.encode("same-password"));
    }

    @Test
    void legacyHashesStillVerifyAndAreFlaggedForUpgrade() {
        String legacy = "{noop}plain-text-from-an-old-system";

        assertThat(encoder.matches("plain-text-from-an-old-system", legacy)).isTrue();
        // At the next successful login, re-hash with the current algorithm and store the result.
        assertThat(encoder.upgradeEncoding(legacy)).isTrue();
        assertThat(encoder.upgradeEncoding(encoder.encode("x"))).isFalse();
    }

    @Test
    void aHashWithoutAnAlgorithmIdIsRefusedRatherThanGuessed() {
        String unprefixed = "$2a$10$abcdefghijklmnopqrstuuVdvW1XcX8mJm8Q2nHnHnHnHnHnHnHnHn";

        assertThatThrownBy(() -> encoder.matches("anything", unprefixed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("each password must have a password encoding prefix");
    }
}
