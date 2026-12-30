package com.digitechgenai.finflow.shared.web;

import java.util.Set;
import java.util.UUID;

/**
 * The authenticated caller, as FinFlow understands them. Built only from the validated access
 * token (and, for customers, the stored link to a FinFlow customer). A sealed type, so code that
 * decides access must handle every kind of caller: the compiler reports a forgotten case.
 */
public sealed interface Caller permits Caller.Customer, Caller.Teller, Caller.Admin {

    /** The identity provider's subject ("sub"): stable, not personal data, used as the audit actor. */
    String subject();

    String role();

    record Customer(String subject, UUID customerId) implements Caller {
        @Override
        public String role() {
            return "CUSTOMER";
        }
    }

    /** A teller serves only the customers of the branches assigned to them in the identity provider. */
    record Teller(String subject, Set<String> branches) implements Caller {
        public Teller {
            branches = Set.copyOf(branches);
        }

        @Override
        public String role() {
            return "TELLER";
        }
    }

    record Admin(String subject) implements Caller {
        @Override
        public String role() {
            return "ADMIN";
        }
    }
}
