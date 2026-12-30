package com.digitechgenai.finflow.shared.web;

import java.io.IOException;

import org.springframework.security.access.AccessDeniedException;

import com.digitechgenai.finflow.audit.application.InvalidAuditCursorException;
import com.digitechgenai.finflow.ledger.application.InvalidHistoryCursorException;
import com.digitechgenai.finflow.shared.security.ProblemDetailsSecurityHandlers;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;

import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import io.micrometer.tracing.Tracer;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.digitechgenai.finflow.risk.client.RiskCheckUnavailableException;
import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;
import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.transfer.domain.InvalidIdempotencyKeyException;

/**
 * Translates exceptions into RFC 9457 Problem Details ({@code application/problem+json}).
 *
 * <p>The superclass already handles Spring MVC's own exceptions (malformed JSON, missing
 * headers, unsupported media types, ...) as Problem Details. This class adds FinFlow's
 * domain exceptions and enriches validation errors with per-field detail.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Seconds a client should wait before retrying after a 503. */
    static final String RETRY_AFTER_SECONDS = "5";

    private final ObjectProvider<Tracer> tracer;
    private final ProblemDetailsSecurityHandlers securityProblems;

    // ObjectProvider: a @WebMvcTest slice has no tracing, and the handler must still work there.
    ApiExceptionHandler(ObjectProvider<Tracer> tracer, ProblemDetailsSecurityHandlers securityProblems) {
        this.tracer = tracer;
        this.securityProblems = securityProblems;
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        List<FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), String.valueOf(error.getDefaultMessage())))
                // Bean Validation reports violations in no guaranteed order; sort for stable output.
                .sorted(Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::message))
                .toList();

        return handleExceptionInternal(ex, validationProblem(ex.getBody(), errors), headers, status, request);
    }

    /**
     * Chapter 19: a constraint on a path variable or query parameter ({@code size=0}) gets the same
     * Problem Details as an invalid body. Before, the superclass answered with no type and only
     * "Validation failure", so a client could not tell which parameter was wrong.
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        List<FieldViolation> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldViolation(result.getMethodParameter().getParameterName(),
                                String.valueOf(error.getDefaultMessage()))))
                .sorted(Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::message))
                .toList();
        return handleExceptionInternal(ex, validationProblem(ex.getBody(), errors), headers, status, request);
    }

    /**
     * Chapter 19: a parameter that cannot be converted ({@code size=twenty}, a malformed UUID) is a
     * validation error too. The value the client sent is not echoed back.
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        String field = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName()
                : String.valueOf(ex.getPropertyName());
        List<FieldViolation> errors = List.of(new FieldViolation(field, "must be " + expected(ex.getRequiredType())));
        return handleExceptionInternal(ex, validationProblem(ProblemDetail.forStatus(status), errors), headers,
                status, request);
    }

    private static String expected(@Nullable Class<?> type) {
        if (type == UUID.class) {
            return "a UUID";
        }
        if (type == Instant.class) {
            return "an ISO-8601 instant such as 2026-12-15T09:00:00Z";
        }
        if (type == int.class || type == Integer.class || type == long.class || type == Long.class) {
            return "a whole number";
        }
        return "a valid " + (type == null ? "value" : type.getSimpleName());
    }

    private static ProblemDetail validationProblem(ProblemDetail problem, List<FieldViolation> errors) {
        problem.setType(ProblemTypes.of("validation-error"));
        problem.setTitle("Request validation failed");
        problem.setDetail("One or more fields are invalid.");
        problem.setProperty("errors", errors);
        return problem;
    }

    /** Adds the request path as "instance" to every Problem Details produced by the superclass. */
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body,
            HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && problem.getInstance() == null && request instanceof ServletWebRequest servletRequest) {
            problem.setInstance(URI.create(servletRequest.getRequest().getRequestURI()));
        }
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            if (problem.getType() == null || ABOUT_BLANK.equals(problem.getType())) {
                // Spring MVC's own errors (405, 406, 415, ...) arrive without a type, which RFC 9457
                // reads as about:blank. FinFlow promises one family of types; derive it from the status.
                problem.setType(ProblemTypes.of(slug(statusCode)));
            }
            addTraceId(problem);
        }
        return response;
    }

    private static final URI ABOUT_BLANK = URI.create("about:blank");

    /** 415 becomes "unsupported-media-type", 405 "method-not-allowed": the status name, in URI form. */
    private static String slug(HttpStatusCode statusCode) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        return status == null ? "http-" + statusCode.value() : status.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** One entry of the "errors" extension member. A record keeps the JSON field order stable. */
    record FieldViolation(String field, String message) {
    }

    @ExceptionHandler(InvalidMoneyException.class)
    ProblemDetail handleInvalidMoney(InvalidMoneyException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-amount", "Invalid amount", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidIdempotencyKeyException.class)
    ProblemDetail handleInvalidKey(InvalidIdempotencyKeyException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-idempotency-key", "Invalid Idempotency-Key",
                ex.getMessage(), request);
    }

    @ExceptionHandler(UnidentifiedCallerException.class)
    ProblemDetail handleUnidentified(UnidentifiedCallerException ex, HttpServletRequest request) {
        return problem(HttpStatus.UNAUTHORIZED, "authentication-required", "Authentication required",
                "A valid access token is required.", request);
    }

    @ExceptionHandler(CustomerProfileNotFoundException.class)
    ProblemDetail handleNoCustomerProfile(CustomerProfileNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "customer-profile-missing", "No customer profile",
                "You are signed in, but your sign-in is not linked to a FinFlow customer.", request);
    }

    @ExceptionHandler(CallerRoleException.class)
    ProblemDetail handleCallerRole(CallerRoleException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "caller-role-invalid", "Role not usable here",
                "Your sign-in must carry exactly one FinFlow role, and it must allow this operation.", request);
    }

    @ExceptionHandler(TellerScopeMissingException.class)
    ProblemDetail handleTellerScope(TellerScopeMissingException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "teller-scope-missing", "No branch assigned",
                "You are signed in as a teller, but no branch is assigned to you.", request);
    }

    /**
     * Method security (@PreAuthorize) throws inside Spring MVC, so this advice sees the exception
     * before Spring Security's filter would. Answer exactly as the filter does for URL rules.
     */
    @ExceptionHandler(AccessDeniedException.class)
    void handleAccessDenied(AccessDeniedException ex, HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        securityProblems.handle(request, response, ex);
    }

    @ExceptionHandler({ InvalidHistoryCursorException.class, InvalidAuditCursorException.class })
    ProblemDetail handleInvalidCursor(IllegalArgumentException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-cursor", "Invalid cursor", ex.getMessage(), request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, ex.code(), "Resource not found", ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    ProblemDetail handleBusinessRule(BusinessRuleViolationException ex, HttpServletRequest request) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, ex.code(), "Business rule violated", ex.getMessage(),
                request);
    }

    @ExceptionHandler(RiskCheckUnavailableException.class)
    ResponseEntity<ProblemDetail> handleRiskCheckUnavailable(RiskCheckUnavailableException ex,
            HttpServletRequest request) {
        // Nothing was debited and nothing was stored, so a retry with the same Idempotency-Key is safe.
        ProblemDetail body = problem(HttpStatus.SERVICE_UNAVAILABLE, "risk-check-unavailable",
                "Risk check unavailable", "The transfer could not be checked and was not made. Retry later "
                        + "with the same Idempotency-Key.", request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
                .body(body);
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ProblemDetail handleLockFailure(PessimisticLockingFailureException ex, HttpServletRequest request) {
        log.warn("Lock conflict on {}: {}", request.getRequestURI(), ex.getMessage());
        return problem(HttpStatus.CONFLICT, "concurrent-update", "Concurrent update",
                "The accounts are busy. Retry the request with the same Idempotency-Key.", request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        // Log the details for operators; never leak them to the client.
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal error",
                "The request could not be processed.", request);
    }

    private ProblemDetail problem(HttpStatus status, String code, String title, String detail,
            HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(ProblemTypes.of(code));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        addTraceId(problem);
        return problem;
    }

    /** The trace ID is the correlation ID: support finds the request's logs and trace with it. */
    private void addTraceId(ProblemDetail problem) {
        String traceId = TraceIds.current(tracer);
        if (traceId != null) {
            problem.setProperty("traceId", traceId);
        }
    }
}
