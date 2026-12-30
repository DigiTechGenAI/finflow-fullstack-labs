package com.digitechgenai.finflow.shared.web;

/** The token does not carry exactly one FinFlow role, or not the one this operation needs. */
public class CallerRoleException extends RuntimeException {

    public CallerRoleException() {
        super("The caller does not have exactly one FinFlow role suitable for this operation");
    }
}
