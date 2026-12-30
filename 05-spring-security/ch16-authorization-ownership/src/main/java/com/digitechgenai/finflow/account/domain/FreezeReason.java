package com.digitechgenai.finflow.account.domain;

/**
 * Why an account was frozen. A code, not free text: free text typed by staff ends up containing
 * names, phone numbers and opinions, and the audit trail must not hold personal data.
 */
public enum FreezeReason {
    SUSPECTED_FRAUD,
    CUSTOMER_REQUEST,
    LEGAL_ORDER
}
