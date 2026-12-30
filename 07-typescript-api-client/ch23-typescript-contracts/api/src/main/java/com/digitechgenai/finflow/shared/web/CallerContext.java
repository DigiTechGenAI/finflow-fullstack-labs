package com.digitechgenai.finflow.shared.web;

import java.util.UUID;

/**
 * Who is making the current request.
 *
 * <p>Chapter 13 used a deliberately insecure header-based placeholder. Since Chapter 15 the
 * implementation is {@code JwtCallerContext}, backed by the validated OAuth2 access token.
 * Chapter 16 adds tellers and admins, who have no customer profile.
 */
public interface CallerContext {

    /**
     * @return the authenticated caller
     * @throws UnidentifiedCallerException      if no caller is authenticated
     * @throws CallerRoleException              if the token does not carry exactly one FinFlow role
     * @throws CustomerProfileNotFoundException if a customer is not linked to a FinFlow customer
     * @throws TellerScopeMissingException      if a teller has no branch assigned
     */
    Caller current();

    /**
     * @return the FinFlow customer ID of the authenticated caller
     * @throws CallerRoleException if the caller is not a customer
     */
    default UUID currentCustomerId() {
        if (current() instanceof Caller.Customer customer) {
            return customer.customerId();
        }
        throw new CallerRoleException();
    }
}
