package com.digitechgenai.finflow.shared.web;

/** A teller whose token names no branch: they may serve nobody, so refuse clearly. */
public class TellerScopeMissingException extends RuntimeException {

    public TellerScopeMissingException() {
        super("Teller has no branch assigned");
    }
}
