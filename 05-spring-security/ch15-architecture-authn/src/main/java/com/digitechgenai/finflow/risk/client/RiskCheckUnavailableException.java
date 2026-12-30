package com.digitechgenai.finflow.risk.client;

/**
 * The risk check gave no usable answer: timeout, connection failure, server error after the
 * retry, a rejected request or an unreadable response. FinFlow fails closed: no answer, no transfer.
 */
public class RiskCheckUnavailableException extends RuntimeException {

    public RiskCheckUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
