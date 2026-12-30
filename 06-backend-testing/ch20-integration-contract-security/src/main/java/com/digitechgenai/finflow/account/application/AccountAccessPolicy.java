package com.digitechgenai.finflow.account.application;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.digitechgenai.finflow.account.application.AccountOwners.Owner;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;
import com.digitechgenai.finflow.shared.web.Caller;
import com.digitechgenai.finflow.shared.web.CallerContext;

/**
 * The one place that decides who may see which account. Referenced by name ("accountAccess")
 * from {@code @PreAuthorize} expressions on {@link AccountQueries}.
 *
 * <p>Rules:
 * <ul>
 * <li>a customer may see their own accounts;</li>
 * <li>a teller may see the accounts of customers in the teller's branches;</li>
 * <li>nobody else, and nobody for an account that does not exist.</li>
 * </ul>
 * Every denial is audited with the real reason. Every teller access is audited, granted or not.
 * The caller learns only "not found": the real reason stays in the audit trail.
 */
@Component("accountAccess")
public class AccountAccessPolicy {

    /** Why access was denied. Audit metadata only; never sent to the client. */
    enum Reason { NOT_FOUND, NOT_OWNER, OUTSIDE_BRANCH, ROLE_NOT_ALLOWED }

    private final AccountOwners owners;
    private final CallerContext callers;
    private final AuditLog audit;

    AccountAccessPolicy(AccountOwners owners, CallerContext callers, AuditLog audit) {
        this.owners = owners;
        this.callers = callers;
        this.audit = audit;
    }

    public boolean canViewAccount(UUID accountId) {
        return decide(AuditAction.ACCOUNT_VIEWED, AuditTarget.ACCOUNT, accountId, owners.ofAccount(accountId));
    }

    public boolean canViewHistory(UUID accountId) {
        return decide(AuditAction.ACCOUNT_HISTORY_VIEWED, AuditTarget.ACCOUNT, accountId, owners.ofAccount(accountId));
    }

    public boolean canServeCustomer(UUID customerId) {
        return decide(AuditAction.CUSTOMER_ACCOUNTS_VIEWED, AuditTarget.CUSTOMER, customerId, owners.customer(customerId));
    }

    /**
     * The transfer path (Chapter 13): the customer must own the source account. Called inside the
     * transfer's transaction, so it throws instead of returning false; the denial is audited in
     * a transaction of its own, so the rollback does not erase it.
     */
    public void requireTransferSource(UUID accountId, UUID customerId) {
        Optional<Owner> owner = owners.ofAccount(accountId);
        if (owner.isPresent() && owner.get().customerId().equals(customerId)) {
            return;
        }
        audit.record(AuditAction.TRANSFER_REQUESTED, AuditTarget.ACCOUNT, accountId, AuditOutcome.DENIED,
                Map.of("role", "CUSTOMER", "reason", (owner.isEmpty() ? Reason.NOT_FOUND : Reason.NOT_OWNER).name()));
        throw new AccountNotFoundException(accountId);
    }

    private boolean decide(AuditAction action, AuditTarget target, UUID targetId, Optional<Owner> owner) {
        Caller caller = callers.current();
        Reason denial = switch (caller) {
            case Caller.Customer customer -> owner.isEmpty() ? Reason.NOT_FOUND
                    : owner.get().customerId().equals(customer.customerId()) ? null : Reason.NOT_OWNER;
            case Caller.Teller teller -> owner.isEmpty() ? Reason.NOT_FOUND
                    : teller.branches().contains(owner.get().branchCode()) ? null : Reason.OUTSIDE_BRANCH;
            case Caller.Admin admin -> Reason.ROLE_NOT_ALLOWED;
        };
        if (denial != null) {
            audit.record(action, target, targetId, AuditOutcome.DENIED,
                    Map.of("role", caller.role(), "reason", denial.name()));
            return false;
        }
        if (caller instanceof Caller.Teller) {
            // Tellers see other people's money: every look is recorded, with the branch that allowed it.
            audit.record(action, target, targetId, AuditOutcome.SUCCEEDED,
                    Map.of("role", caller.role(), "branch", owner.get().branchCode()));
        }
        return true;
    }
}
