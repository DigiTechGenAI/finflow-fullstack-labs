package com.digitechgenai.finflow.bff;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * The BFF's security: a browser session after an OpenID Connect login, and CSRF protection, because
 * the session cookie is sent by the browser on its own. That is exactly the case CSRF attacks exploit,
 * and the reason the FinFlow API (bearer tokens only) can leave CSRF protection off while this server must not.
 */
@Configuration(proxyBeanMethods = false)
class BffSecurityConfiguration {

    @Bean
    SecurityFilterChain bffSecurity(HttpSecurity http, ClientRegistrationRepository registrations,
            BffProperties properties) throws Exception {
        requireClientSecret(registrations);

        RequestMatcher api = PathPatternRequestMatcher.withDefaults().matcher("/api/**");

        OidcClientInitiatedLogoutSuccessHandler keycloakLogout = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        keycloakLogout.setPostLogoutRedirectUri(properties.postLogoutRedirectUri());
        // The app logs out with fetch (it must send the X-XSRF-TOKEN header), and fetch cannot follow a
        // redirect to another origin on the page's behalf. So: 202 with Keycloak's logout URL in Location,
        // and the app sends the whole browser there (window.location), which ends the Keycloak session too.
        keycloakLogout.setRedirectStrategy((request, response, url) -> {
            response.setStatus(HttpStatus.ACCEPTED.value());
            response.setHeader("Location", url);
        });

        // Remember a page the user asked for before signing in, but never an API call: replaying
        // /api/v1/accounts as a page after login would show the browser raw JSON.
        HttpSessionRequestCache pagesOnly = new HttpSessionRequestCache();
        pagesOnly.setRequestMatcher(new NegatedRequestMatcher(api));

        http.authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/error").permitAll()
                        .anyRequest().authenticated())
                // Authorization Code flow with Keycloak; the tokens are kept in the HTTP session, server side.
                .oauth2Login(Customizer.withDefaults())
                .requestCache(cache -> cache.requestCache(pagesOnly))
                // The Angular app calls /api/** with fetch: it needs a 401 it can react to, not a redirect
                // to a login page that fetch would follow silently. Pages still get the redirect.
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), api))
                // Token in a cookie the app's JavaScript can read (XSRF-TOKEN), echoed back in the
                // X-XSRF-TOKEN header on every POST. Angular's HttpClient does this by default.
                .csrf(csrf -> csrf.spa())
                // End the session here and at Keycloak (RP-initiated logout).
                .logout(logout -> logout.logoutSuccessHandler(keycloakLogout));
        return http.build();
    }

    /** Gets the user's access token from the session for each API call, refreshing it when it has expired. */
    @Bean
    OAuth2AuthorizedClientManager authorizedClientManager(ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientRepository authorizedClients) {
        DefaultOAuth2AuthorizedClientManager manager =
                new DefaultOAuth2AuthorizedClientManager(registrations, authorizedClients);
        manager.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder()
                .authorizationCode()
                .refreshToken()
                .build());
        return manager;
    }

    /** A confidential client without its secret would fail at the first login; fail at start-up instead. */
    static void requireClientSecret(ClientRegistrationRepository registrations) {
        String secret = registrations.findByRegistrationId("keycloak").getClientSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "No client secret for 'finflow-bff': set FINFLOW_BFF_CLIENT_SECRET or mount it as a secret file");
        }
    }
}
