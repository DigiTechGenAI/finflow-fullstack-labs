package com.digitechgenai.finflow.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Method security works through a proxy, like @Transactional (Chapter 12). Two consequences that
 * generated code gets wrong: a call from inside the same object skips the check, and without
 * @EnableMethodSecurity the annotation does nothing at all.
 */
class MethodSecurityLearningTest {

    static class Vault {

        @PreAuthorize("hasRole('ADMIN')")
        public String secret() {
            return "the vault is open";
        }

        /** Calls secret() on "this", not on the proxy. */
        public String secretViaSelfInvocation() {
            return secret();
        }
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static void signInAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("someone", null, role));
    }

    // Not @Configuration: the application's component scan would pick that up in every other test.
    @EnableMethodSecurity
    static class WithMethodSecurity {
        @Bean
        Vault vault() {
            return new Vault();
        }
    }

    static class WithoutMethodSecurity {
        @Bean
        Vault vault() {
            return new Vault();
        }
    }

    @SpringJUnitConfig(WithMethodSecurity.class)
    @org.junit.jupiter.api.Nested
    class Enabled {

        @Autowired
        Vault vault;

        @Test
        void theProxyChecksTheRole() {
            signInAs("ROLE_CUSTOMER");
            assertThatThrownBy(vault::secret).isInstanceOf(AccessDeniedException.class);
        }

        @Test
        void selfInvocationSkipsTheCheck() {
            signInAs("ROLE_CUSTOMER");
            assertThat(vault.secretViaSelfInvocation()).isEqualTo("the vault is open");
        }
    }

    @SpringJUnitConfig(WithoutMethodSecurity.class)
    @org.junit.jupiter.api.Nested
    class NotEnabled {

        @Autowired
        Vault vault;

        @Test
        void theAnnotationAloneDoesNothing() {
            signInAs("ROLE_CUSTOMER");
            assertThat(vault.secret()).isEqualTo("the vault is open");
        }
    }
}
