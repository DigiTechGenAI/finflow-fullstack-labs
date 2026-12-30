package com.digitechgenai.finflow.ledger.analytics;

import com.digitechgenai.finflow.account.domain.AccountId;

/** How many ledger entries an account has. */
public record AccountActivity(AccountId accountId, long entries) {
}
