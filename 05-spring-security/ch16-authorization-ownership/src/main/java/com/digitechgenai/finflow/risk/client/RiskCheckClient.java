package com.digitechgenai.finflow.risk.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Client for the external risk-check service (simulated in this book). Answers APPROVE or
 * DECLINE, or throws {@link RiskCheckUnavailableException}. Never called inside a database transaction.
 */
@Component
public class RiskCheckClient {

    private static final Logger log = LoggerFactory.getLogger(RiskCheckClient.class);

    private final RestClient restClient;
    private final RetryTemplate retryTemplate;

    RiskCheckClient(@Qualifier("riskCheckRestClient") RestClient restClient,
            @Qualifier("riskCheckRetryTemplate") RetryTemplate retryTemplate) {
        this.restClient = restClient;
        this.retryTemplate = retryTemplate;
    }

    public RiskDecision assess(RiskAssessmentRequest request) {
        AssessmentResponse response;
        try {
            response = retryTemplate.execute(() -> call(request));
        } catch (RetryException ex) {
            Throwable last = ex.getLastException();
            log.warn("Risk check unavailable after {} attempt(s): {}", ex.getExceptions().size(), last.toString());
            throw new RiskCheckUnavailableException("The risk check did not answer", last);
        }
        return switch (response.decision() == null ? "" : response.decision()) {
            case "APPROVE" -> RiskDecision.approve();
            case "DECLINE" -> RiskDecision.decline(response.reasonCode());
            // An answer we do not understand is not an approval: fail closed.
            default -> throw new RiskCheckUnavailableException(
                    "Unrecognised risk decision: " + response.decision(), null);
        };
    }

    private AssessmentResponse call(RiskAssessmentRequest request) {
        AssessmentResponse body = restClient.post()
                .uri("/v1/assessments")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(AssessmentResponse.class);
        if (body == null) {
            throw new IllegalStateException("Empty risk-check response");
        }
        return body;
    }

    /** Wire format of the service's answer. */
    record AssessmentResponse(String decision, String reasonCode) {
    }
}
