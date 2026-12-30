package com.digitechgenai.finflow.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Chapter 17: a configuration mistake in the origin list stops the application at start-up. */
class CorsPropertiesTest {

    @ParameterizedTest
    @ValueSource(strings = { "https://app.finflow.example", "http://localhost:4200" })
    void acceptsExactOrigins(String origin) {
        assertThat(new CorsProperties(List.of(origin), Duration.ofHours(1)).allowedOrigins()).containsExactly(origin);
    }

    @ParameterizedTest
    @ValueSource(strings = { "*", "https://*.finflow.example", "https://app.finflow.example/",
            "https://app.finflow.example/login", "app.finflow.example", "file:///tmp/app", "null" })
    void refusesAnythingElse(String origin) {
        assertThatThrownBy(() -> new CorsProperties(List.of(origin), Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not an exact origin");
    }
}
