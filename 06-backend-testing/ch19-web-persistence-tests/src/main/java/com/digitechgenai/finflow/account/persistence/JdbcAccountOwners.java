package com.digitechgenai.finflow.account.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.digitechgenai.finflow.account.application.AccountOwners;

/** The two queries AccountAccessPolicy used to run itself (Chapters 16-17), moved here unchanged. */
@Repository
class JdbcAccountOwners implements AccountOwners {

    private final JdbcClient jdbc;

    JdbcAccountOwners(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Owner> ofAccount(UUID accountId) {
        return jdbc.sql("""
                select c.id, c.branch_code
                from account a join customer c on c.id = a.customer_id
                where a.id = :accountId""")
                .param("accountId", accountId)
                .query((rs, n) -> new Owner(rs.getObject("id", UUID.class), rs.getString("branch_code")))
                .optional();
    }

    @Override
    public Optional<Owner> customer(UUID customerId) {
        return jdbc.sql("select id, branch_code from customer where id = :customerId")
                .param("customerId", customerId)
                .query((rs, n) -> new Owner(rs.getObject("id", UUID.class), rs.getString("branch_code")))
                .optional();
    }
}
