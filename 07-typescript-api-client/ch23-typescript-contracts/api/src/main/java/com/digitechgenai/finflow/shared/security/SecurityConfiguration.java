package com.digitechgenai.finflow.shared.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.header.writers.CrossOriginResourcePolicyHeaderWriter.CrossOriginResourcePolicy;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * FinFlow is an OAuth2 resource server: it accepts access tokens issued by Keycloak and never
 * sees a password. Token validation (signature, issuer, audience, expiry) and the mapping of
 * Keycloak roles to authorities are configured in application.yaml.
 *
 * <p>Two filter chains, tried in order. The first matching chain handles the request. Chapter 23 adds a
 * third, first in order, that exists only when the OpenAPI document is switched on.
 */
@Configuration(proxyBeanMethods = false)
// Chapter 16: @PreAuthorize on service methods. Without this annotation they are silently ignored.
@EnableMethodSecurity
@EnableConfigurationProperties(CorsProperties.class)
public class SecurityConfiguration {

    private final String issuer;

    SecurityConfiguration(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer) {
        this.issuer = issuer;
    }

    /**
     * Chapter 23. The OpenAPI document, readable without a token, but only where it is switched on
     * (springdoc.api-docs.enabled=true: the local profile and the contract test). Everywhere else this chain
     * does not exist, and the document's paths fall through to the API chain's deny-by-default.
     */
    @Bean
    @Order(0)
    @ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
    SecurityFilterChain apiDocsSecurity(HttpSecurity http) throws Exception {
        http.securityMatcher("/v3/api-docs", "/v3/api-docs/**")
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable());
        return http.build();
    }

    /** Actuator endpoints, on whichever port they are served. */
    @Bean
    @Order(1)
    SecurityFilterChain actuatorSecurity(HttpSecurity http, ProblemDetailsSecurityHandlers problems)
            throws Exception {
        http.securityMatcher(EndpointRequest.toAnyEndpoint())
                .authorizeHttpRequests(auth -> auth
                        // Probes come from the platform, which has no token.
                        .requestMatchers(EndpointRequest.to("health", "info")).permitAll()
                        .anyRequest().hasRole("ADMIN"));
        return stateless(http, problems).build();
    }

    /** Everything else: the business API. */
    @Bean
    @Order(2)
    SecurityFilterChain apiSecurity(HttpSecurity http, ProblemDetailsSecurityHandlers problems) throws Exception {
        http
                // Chapter 17. Uses the CorsConfigurationSource bean below. Runs before authentication, so a
                // browser's preflight (OPTIONS, no token) is answered here and never reaches denyAll().
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/transfers").hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.GET, "/api/v1/transfers/*").hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.GET, "/api/v1/transfer-policy").authenticated()
                // Chapter 16. These rules check the role only: a coarse outer fence. Which account a caller
                // may see is decided by AccountAccessPolicy, through @PreAuthorize on the services.
                .requestMatchers(HttpMethod.GET, "/api/v1/accounts").hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.GET, "/api/v1/accounts/*", "/api/v1/accounts/*/transactions")
                        .hasAnyRole("CUSTOMER", "TELLER")
                .requestMatchers(HttpMethod.GET, "/api/v1/teller/customers/*/accounts").hasRole("TELLER")
                .requestMatchers(HttpMethod.POST, "/api/v1/admin/accounts/*/freeze").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/audit-events").hasRole("ADMIN")
                // Spring Boot's error page, reached by an internal forward after an unhandled error.
                .requestMatchers("/error").permitAll()
                // Deny by default: a new endpoint is closed until someone writes a rule for it.
                .anyRequest().denyAll());
        return stateless(http, problems).build();
    }

    /**
     * Chapter 17. Which browser origins may read API responses, which request headers they may send,
     * and which response headers their JavaScript may read. No credentials mode: the Angular app sends
     * a bearer token it holds itself, never a cookie (section 17.3.4).
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
        CorsConfiguration api = new CorsConfiguration();
        api.setAllowedOrigins(properties.allowedOrigins());
        api.setAllowedMethods(List.of("GET", "POST"));
        api.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "traceparent"));
        api.setExposedHeaders(List.of("Location", "Retry-After", "Idempotent-Replayed", "WWW-Authenticate"));
        api.setAllowCredentials(false);
        api.setMaxAge(properties.maxAge());

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", api);
        return source;
    }

    private HttpSecurity stateless(HttpSecurity http, ProblemDetailsSecurityHandlers problems) throws Exception {
        return http
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(problems)
                        // The DSL has no setting for the bearer filter's failure handler; an object post-processor
                        // is Spring Security's way to reach it. See ProblemDetailsSecurityHandlers.onAuthenticationFailure.
                        .withObjectPostProcessor(new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                            @Override
                            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                                filter.setAuthenticationFailureHandler(problems);
                                return filter;
                            }
                        })
                        // RFC 9728 metadata, served by Spring Security 7 at /.well-known/oauth-protected-resource
                        // and linked from every 401. The defaults name no authorization server and claim
                        // certificate-bound tokens, which FinFlow does not use; state the truth instead.
                        .protectedResourceMetadata(metadata -> metadata.protectedResourceMetadataCustomizer(
                                builder -> builder.authorizationServer(issuer)
                                        .resourceName("FinFlow API (educational simulation)")
                                        .tlsClientCertificateBoundAccessTokens(false))))
                .exceptionHandling(exceptions -> exceptions.accessDeniedHandler(problems))
                // Every request carries its own token: no HTTP session, no session cookie.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // CSRF exploits credentials the browser attaches by itself (cookies). A bearer token
                // is attached by our own code, never automatically, so there is nothing to forge.
                // Chapter 17: still true for the API. The BFF (bff/), which does use a session cookie, turns it on.
                .csrf(csrf -> csrf.disable())
                // Chapter 17. Spring Security's defaults stay on: nosniff, Cache-Control: no-store, X-Frame-Options:
                // DENY, HSTS on HTTPS requests. Added for a JSON API: nothing in a response may load or run
                // anything, no page may frame it, no Referer leaks a URL onwards, and no other origin may embed
                // it with <img> or <script>. CORS reads (fetch) are not affected by Cross-Origin-Resource-Policy.
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .crossOriginResourcePolicy(corp -> corp.policy(CrossOriginResourcePolicy.SAME_ORIGIN)));
    }
}
