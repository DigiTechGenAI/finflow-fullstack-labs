package com.digitechgenai.finflow.shared.web;

/**
 * The caller is authenticated, but their identity is not linked to a FinFlow customer.
 * Mapped to HTTP 403: who they are is known; acting as a customer is not allowed.
 */
public class CustomerProfileNotFoundException extends RuntimeException {

    public CustomerProfileNotFoundException() {
        super("The signed-in user has no FinFlow customer profile");
    }
}
