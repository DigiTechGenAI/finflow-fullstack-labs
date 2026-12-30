package com.digitechgenai.finflow.account.application;

import java.util.Optional;
import java.util.UUID;

/**
 * Who owns an account, and which branch a customer belongs to: the only facts AccountAccessPolicy
 * needs from the database (Chapter 18).
 *
 * <p>An interface so that the policy's rules can be unit-tested with a simple in-memory fake. The
 * production implementation, {@code JdbcAccountOwners}, is covered by the integration tests.
 */
public interface AccountOwners {

    /** The owner of an account, or empty if the account does not exist. */
    Optional<Owner> ofAccount(UUID accountId);

    /** The customer themselves, or empty if the customer does not exist. */
    Optional<Owner> customer(UUID customerId);

    record Owner(UUID customerId, String branchCode) {
    }
}
