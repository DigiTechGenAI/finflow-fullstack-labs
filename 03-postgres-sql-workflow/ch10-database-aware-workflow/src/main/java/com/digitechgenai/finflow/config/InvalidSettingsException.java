package com.digitechgenai.finflow.config;

/** A setting is missing or malformed. The message says which one and what to do; it never contains a secret. */
public class InvalidSettingsException extends RuntimeException {

    public InvalidSettingsException(String message) {
        super(message);
    }
}
