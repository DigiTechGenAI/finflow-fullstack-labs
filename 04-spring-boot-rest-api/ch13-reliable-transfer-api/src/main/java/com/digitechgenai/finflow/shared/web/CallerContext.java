package com.digitechgenai.finflow.shared.web;

import java.util.UUID;

/**
 * Who is making the current request.
 *
 * <p>Chapter 13 uses {@link DemoHeaderCallerContext}, a deliberately insecure placeholder.
 * Chapter 15 replaces it with an implementation backed by the validated OAuth2 access token.
 * Application code depends only on this interface, so the swap does not touch it.
 */
public interface CallerContext {

    UUID currentCustomerId();
}
