package com.digitechgenai.finflow.shared.web;

import java.util.UUID;

/**
 * Who is making the current request.
 *
 * <p>Chapter 13 used a deliberately insecure header-based placeholder. Since Chapter 15 the
 * implementation is {@code JwtCallerContext}, backed by the validated OAuth2 access token.
 * Application code depends only on this interface, so the swap did not touch it.
 */
public interface CallerContext {

    /**
     * @return the FinFlow customer ID of the authenticated caller
     * @throws UnidentifiedCallerException     if no caller is authenticated
     * @throws CustomerProfileNotFoundException if the caller is not linked to a customer
     */
    UUID currentCustomerId();
}
