package com.digitechgenai.finflow.shared.security;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.micrometer.tracing.Tracer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import com.digitechgenai.finflow.shared.web.ProblemTypes;
import com.digitechgenai.finflow.shared.web.TraceIds;

/**
 * 401 and 403 answers from the security filter chain, in the same Problem Details format as
 * every other FinFlow error.
 *
 * <p>These run in a servlet filter, before Spring MVC, so {@code @RestControllerAdvice} never
 * sees them. Spring Security's bearer-token handlers still set the status and the
 * {@code WWW-Authenticate} header (RFC 6750); this class only adds the body.
 */
@Component
public class ProblemDetailsSecurityHandlers
        implements AuthenticationEntryPoint, AccessDeniedHandler, AuthenticationFailureHandler {

    /** Seconds a client should wait before retrying when tokens cannot be checked. */
    static final String RETRY_AFTER_SECONDS = "5";

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsSecurityHandlers.class);

    private final AuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
    private final AccessDeniedHandler bearerAccessDenied = new BearerTokenAccessDeniedHandler();
    private final JsonMapper json;
    private final ObjectProvider<Tracer> tracer;

    public ProblemDetailsSecurityHandlers(JsonMapper json, ObjectProvider<Tracer> tracer) {
        this.json = json;
        this.tracer = tracer;
    }

    /** No token, or a token that failed validation (signature, issuer, audience, expiry). */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException ex) throws IOException, ServletException {
        // The reason goes to the log, where the traceId finds it; never the token itself.
        log.atInfo().addKeyValue("reason", ex.getMessage()).log("Request rejected: not authenticated");
        bearerEntryPoint.commence(request, response, ex);
        // The body is for people and stays generic. The WWW-Authenticate header, for client code,
        // carries Spring Security's reason ("Jwt expired at ...", "The aud claim is not valid").
        // That reveals nothing a token holder cannot read from the token itself.
        write(request, response, "authentication-required", "Authentication required",
                "A valid access token is required.");
    }

    /**
     * Token validation failed. Usually the client's fault (bad token: 401), but if Spring Security
     * could not check the token at all, for example because Keycloak's key endpoint was unreachable,
     * it raises AuthenticationServiceException. By default that escapes the filter chain and becomes
     * a bare 500. The client did nothing wrong, and a retry may work: 503.
     */
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException ex) throws IOException, ServletException {
        if (!(ex instanceof AuthenticationServiceException)) {
            commence(request, response, ex);
            return;
        }
        log.atWarn().addKeyValue("reason", ex.getMessage()).log("Request rejected: token could not be checked");
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
        write(request, response, "authentication-unavailable", "Authentication unavailable",
                "Your sign-in could not be checked right now. Please try again shortly.");
    }

    /** A valid token whose roles do not allow this request. */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException ex) throws IOException, ServletException {
        log.atInfo().addKeyValue("path", request.getRequestURI()).log("Request rejected: access denied");
        bearerAccessDenied.handle(request, response, ex);
        write(request, response, "access-denied", "Access denied",
                "You are signed in, but you are not allowed to do this.");
    }

    private void write(HttpServletRequest request, HttpServletResponse response, String code, String title,
            String detail) throws IOException {
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", ProblemTypes.of(code).toString());
        problem.put("title", title);
        problem.put("status", response.getStatus());
        problem.put("detail", detail);
        problem.put("instance", request.getRequestURI());
        String traceId = TraceIds.current(tracer);
        if (traceId != null) {
            problem.put("traceId", traceId);
        }
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
