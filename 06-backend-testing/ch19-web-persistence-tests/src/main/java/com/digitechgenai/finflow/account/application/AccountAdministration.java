package com.digitechgenai.finflow.account.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.FreezeReason;
import com.digitechgenai.finflow.account.persistence.AccountRepository;
import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;

/** Administrative changes to accounts. Each one is audited in the same transaction as the change. */
@Service
public class AccountAdministration {

    private final AccountRepository accounts;
    private final AuditLog audit;

    AccountAdministration(AccountRepository accounts, AuditLog audit) {
        this.accounts = accounts;
        this.audit = audit;
    }

    /**
     * Freezes an account. Takes the same row lock as a transfer (Chapter 12), so a freeze waits for
     * a transfer in progress, and a transfer that starts afterwards sees FROZEN and is refused.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Account freeze(UUID accountId, FreezeReason reason, String caseReference) {
        Account account = accounts.lockAllByIdOrdered(List.of(accountId)).stream().findFirst()
                .orElseThrow(() -> new AccountNotFoundException(accountId));
        boolean changed = account.freeze();
        audit.recordInCurrentTransaction(AuditAction.ACCOUNT_FROZEN, AuditTarget.ACCOUNT, accountId,
                changed ? AuditOutcome.SUCCEEDED : AuditOutcome.NO_CHANGE,
                Map.of("reasonCode", reason.name(), "caseReference", caseReference));
        return account;
    }
}
