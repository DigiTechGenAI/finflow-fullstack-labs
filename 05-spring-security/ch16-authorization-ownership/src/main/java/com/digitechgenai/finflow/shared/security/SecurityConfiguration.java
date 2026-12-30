package com.digitechgenai.finflow.shared.security;

import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * FinFlow is an OAuth2 resource server: it accepts access tokens issued by Keycloak and never
 * sees a password. Token validation (signature, issuer, audience, expiry) and the mapping of
 * Keycloak roles to authorities are configured in application.yaml.
 *
 * <p>Two filter chains, tried in order. The first matching chain handles the request.
 */
@Configuration(proxyBeanMethods = false)
// Chapter 16: @PreAuthorize on service methods. Without this annotation they are silently ignored.
@EnableMethodSecurity
public class SecurityConfiguration {

    private final String issuer;

    SecurityConfiguration(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer) {
        this.issuer = issuer;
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
        http.authorizeHttpRequests(auth -> auth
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
                // Chapter 17 revisits this for the browser and the BFF alternative.
                .csrf(csrf -> csrf.disable());
    }
}
