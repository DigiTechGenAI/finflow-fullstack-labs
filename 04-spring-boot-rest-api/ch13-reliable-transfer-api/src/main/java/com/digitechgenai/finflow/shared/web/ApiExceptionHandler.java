package com.digitechgenai.finflow.shared.web;

import java.net.URI;
import java.util.Comparator;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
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
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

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

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        List<FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), String.valueOf(error.getDefaultMessage())))
                // Bean Validation reports violations in no guaranteed order; sort for stable output.
                .sorted(Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::message))
                .toList();

        ProblemDetail problem = ex.getBody();
        problem.setType(ProblemTypes.of("validation-error"));
        problem.setTitle("Request validation failed");
        problem.setDetail("One or more fields are invalid.");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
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
        return response;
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
                "The request does not identify a customer.", request);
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

    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail,
            HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(ProblemTypes.of(code));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }
}
