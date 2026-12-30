package com.digitechgenai.finflow.account.domain;

import java.util.UUID;

import com.digitechgenai.finflow.shared.error.ResourceNotFoundException;

public class CustomerNotFoundException extends ResourceNotFoundException {

    public CustomerNotFoundException(UUID customerId) {
        super("customer-not-found", "Customer " + customerId + " was not found.");
    }
}
