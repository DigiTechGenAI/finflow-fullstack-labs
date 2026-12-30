package com.digitechgenai.finflow.shared.security;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.digitechgenai.finflow.account.application.CustomerDirectory;
import com.digitechgenai.finflow.shared.web.Caller;
import com.digitechgenai.finflow.shared.web.CallerContext;
import com.digitechgenai.finflow.shared.web.CallerRoleException;
import com.digitechgenai.finflow.shared.web.CustomerProfileNotFoundException;
import com.digitechgenai.finflow.shared.web.TellerScopeMissingException;
import com.digitechgenai.finflow.shared.web.UnidentifiedCallerException;

/**
 * The caller is whoever the validated access token says they are. Nothing the client sends
 * besides that token (headers, body fields, query parameters) can change the answer.
 */
@Component
class JwtCallerContext implements CallerContext {

    private static final Set<String> FINFLOW_ROLES = Set.of("ROLE_CUSTOMER", "ROLE_TELLER", "ROLE_ADMIN");

    /** Keycloak group paths, from the "branch groups" mapper in keycloak/finflow-realm.json. */
    static final String BRANCH_GROUPS_CLAIM = "groups";
    static final String BRANCH_GROUP_PREFIX = "/branches/";

    private final CustomerDirectory customers;

    JwtCallerContext(CustomerDirectory customers) {
        this.customers = customers;
    }

    @Override
    public Caller current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            throw new UnidentifiedCallerException();
        }
        Set<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(FINFLOW_ROLES::contains)
                .collect(Collectors.toSet());
        // Separation of duties: one sign-in, one FinFlow role. A teller who is also a customer of
        // the bank signs in twice, with two identities, and each session is judged on its own.
        if (roles.size() != 1) {
            throw new CallerRoleException();
        }
        Jwt jwt = token.getToken();
        String subject = jwt.getSubject();
        return switch (roles.iterator().next()) {
            // "sub" is unique per user within one issuer. FinFlow trusts exactly one issuer;
            // with several, the link would have to be (issuer, subject).
            case "ROLE_CUSTOMER" -> new Caller.Customer(subject, customers.findCustomerIdBySubject(subject)
                    .orElseThrow(CustomerProfileNotFoundException::new));
            case "ROLE_TELLER" -> new Caller.Teller(subject, branchesOf(jwt));
            default -> new Caller.Admin(subject);
        };
    }

    private static Set<String> branchesOf(Jwt jwt) {
        List<String> groups = jwt.getClaimAsStringList(BRANCH_GROUPS_CLAIM);
        Set<String> branches = groups == null ? Set.of() : groups.stream()
                .filter(group -> group.startsWith(BRANCH_GROUP_PREFIX))
                .map(group -> group.substring(BRANCH_GROUP_PREFIX.length()))
                .filter(branch -> !branch.isEmpty() && !branch.contains("/"))
                .collect(Collectors.toSet());
        if (branches.isEmpty()) {
            throw new TellerScopeMissingException();
        }
        return branches;
    }
}
