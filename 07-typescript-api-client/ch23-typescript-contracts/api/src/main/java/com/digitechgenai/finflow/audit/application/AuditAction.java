package com.digitechgenai.finflow.audit.application;

/** What was attempted. A fixed list, so the audit trail can be searched and counted reliably. */
public enum AuditAction {
    ACCOUNT_VIEWED,
    ACCOUNT_HISTORY_VIEWED,
    CUSTOMER_ACCOUNTS_VIEWED,
    TRANSFER_REQUESTED,
    TRANSFER_VIEWED,
    TRANSFER_COMPLETED,
    ACCOUNT_FROZEN,
    AUDIT_SEARCHED
}
