package com.digitechgenai.finflow.account.application;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Links an identity-provider subject (the token's "sub" claim) to a FinFlow customer.
 *
 * <p>The identity provider owns who someone is; FinFlow owns what they may do with which
 * accounts. The link between the two is data, stored in {@code customer.external_subject}
 * (Chapter 12 schema), not an assumption that both systems use the same ID.
 */
@Component
public class CustomerDirectory {

    private final JdbcClient jdbc;

    CustomerDirectory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> findCustomerIdBySubject(String subject) {
        return jdbc.sql("select id from customer where external_subject = :subject")
                .param("subject", subject)
                .query(UUID.class)
                .optional();
    }
}
