package com.digitechgenai.finflow.config;

import java.util.Map;
import java.util.Objects;

/**
 * Where the database is and how to log in, read by hand from environment variables. Chapter 11 replaces this
 * class with Spring Boot's typed configuration; the rules stay the same: check everything at startup, and
 * never print the password.
 */
public record DatabaseSettings(String url, String user, String password) {

    public static final String URL_VARIABLE = "FINFLOW_DB_URL";
    public static final String USER_VARIABLE = "FINFLOW_DB_USER";
    public static final String PASSWORD_VARIABLE = "FINFLOW_DB_PASSWORD";

    /** The lab's compose.yaml publishes PostgreSQL on this port unless FINFLOW_CH10_DB_PORT says otherwise. */
    public static final String DEFAULT_URL = "jdbc:postgresql://localhost:5439/finflow";
    public static final String DEFAULT_USER = "finflow";

    public DatabaseSettings {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(password, "password");
        if (!url.startsWith("jdbc:postgresql://")) {
            throw new InvalidSettingsException(URL_VARIABLE + " must start with jdbc:postgresql:// (it was: " + url + ")");
        }
        if (user.isBlank()) {
            throw new InvalidSettingsException(USER_VARIABLE + " must not be blank");
        }
        if (password.isEmpty()) {
            throw new InvalidSettingsException(PASSWORD_VARIABLE + " must not be empty");
        }
    }

    /**
     * Reads the three variables. URL and user have defaults that match the lab's compose.yaml; the password has
     * none, so that a missing secret stops the program with a clear message instead of a failed login.
     */
    public static DatabaseSettings fromEnvironment(Map<String, String> environment) {
        String password = environment.get(PASSWORD_VARIABLE);
        if (password == null || password.isEmpty()) {
            throw new InvalidSettingsException(PASSWORD_VARIABLE + " is not set. Set it to the database password"
                    + " (for the lab's compose.yaml: the value in its POSTGRES_PASSWORD).");
        }
        return new DatabaseSettings(valueOrDefault(environment, URL_VARIABLE, DEFAULT_URL),
                valueOrDefault(environment, USER_VARIABLE, DEFAULT_USER), password);
    }

    private static String valueOrDefault(Map<String, String> environment, String name, String fallback) {
        String value = environment.get(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    /** Records print every component by default; this one must not print the password. */
    @Override
    public String toString() {
        return "DatabaseSettings[url=" + url + ", user=" + user + ", password=****]";
    }
}
