package com.digitechgenai.finflow.account.application;

import java.util.UUID;

import org.aopalliance.intercept.MethodInvocation;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.MethodAuthorizationDeniedHandler;
import org.springframework.stereotype.Component;

import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.CustomerNotFoundException;

/**
 * Turns a denied {@code @PreAuthorize} into the same "not found" that a missing record produces,
 * so a caller cannot tell "exists, but not yours" from "does not exist". The convention: the
 * method's first argument is the ID that was asked for.
 */
final class NotFoundOnDenial {

    private NotFoundOnDenial() {
    }

    @Component
    static final class Account implements MethodAuthorizationDeniedHandler {
        @Override
        public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
            throw new AccountNotFoundException((UUID) invocation.getArguments()[0]);
        }
    }

    @Component
    static final class Customer implements MethodAuthorizationDeniedHandler {
        @Override
        public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
            throw new CustomerNotFoundException((UUID) invocation.getArguments()[0]);
        }
    }
}
