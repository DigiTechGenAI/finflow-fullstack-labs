package com.digitechgenai.finflow.shared.security;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.digitechgenai.finflow.account.application.CustomerDirectory;
import com.digitechgenai.finflow.shared.web.CallerContext;
import com.digitechgenai.finflow.shared.web.CustomerProfileNotFoundException;
import com.digitechgenai.finflow.shared.web.UnidentifiedCallerException;

/**
 * The caller is whoever the validated access token says they are. Nothing the client sends
 * besides that token (headers, body fields, query parameters) can change the answer.
 */
@Component
class JwtCallerContext implements CallerContext {

    private final CustomerDirectory customers;

    JwtCallerContext(CustomerDirectory customers) {
        this.customers = customers;
    }

    @Override
    public UUID currentCustomerId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            throw new UnidentifiedCallerException();
        }
        // "sub" is unique per user within one issuer. FinFlow trusts exactly one issuer;
        // with several, the link would have to be (issuer, subject).
        return customers.findCustomerIdBySubject(token.getToken().getSubject())
                .orElseThrow(CustomerProfileNotFoundException::new);
    }
}
