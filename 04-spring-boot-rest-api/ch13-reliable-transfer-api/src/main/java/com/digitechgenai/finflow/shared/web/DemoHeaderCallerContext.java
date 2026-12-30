package com.digitechgenai.finflow.shared.web;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * WARNING — TEACHING PLACEHOLDER, NOT AUTHENTICATION.
 *
 * <p>Trusts a client-supplied header to identify the customer. Any caller can impersonate
 * any customer. It exists only so that Chapter 13 can exercise ownership rules before
 * Spring Security is introduced in Chapter 15, where this class is deleted.
 */
@Component
public class DemoHeaderCallerContext implements CallerContext {

    public static final String HEADER = "X-Demo-Customer-Id";

    @Override
    public UUID currentCustomerId() {
        HttpServletRequest request =
                ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
        String value = request.getHeader(HEADER);
        if (value == null || value.isBlank()) {
            throw new UnidentifiedCallerException();
        }
        try {
            return UUID.fromString(value.strip());
        } catch (IllegalArgumentException ex) {
            throw new UnidentifiedCallerException();
        }
    }
}
