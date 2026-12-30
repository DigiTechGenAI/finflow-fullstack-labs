package com.digitechgenai.finflow.shared.security;

import java.util.List;
import java.util.Map;

import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

/**
 * Points every test application context at TestTokens' JWK Set, before the context starts.
 *
 * <p>Registered in META-INF/spring.factories, so no test class has to remember it. It must run
 * this early: Spring Boot reads jwk-set-uri while evaluating auto-configuration conditions, and a
 * DynamicPropertyRegistrar bean is processed too late for that (Chapter 15.6.5).
 */
class TestTokensContextCustomizerFactory implements ContextCustomizerFactory {

    @Override
    public ContextCustomizer createContextCustomizer(Class<?> testClass,
            List<ContextConfigurationAttributes> configAttributes) {
        return new JwkSetUriCustomizer();
    }

    /** A record: equal instances let Spring reuse cached test contexts. */
    record JwkSetUriCustomizer() implements ContextCustomizer {

        @Override
        public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration config) {
            // Fills the placeholder in application.yaml (jwk-set-uri: ${FINFLOW_OIDC_JWK_SET_URI}) rather
            // than the property itself, so a test that talks to a real Keycloak can still set
            // spring.security.oauth2.resourceserver.jwt.jwk-set-uri with @DynamicPropertySource.
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("finflowTestTokens",
                    Map.of("FINFLOW_OIDC_JWK_SET_URI", TestTokens.jwkSetUri().toString())));
        }
    }
}
