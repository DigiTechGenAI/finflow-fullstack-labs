package com.digitechgenai.finflow.account.application;

import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.method.HandleAuthorizationDenied;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.persistence.AccountRepository;
import com.digitechgenai.finflow.ledger.application.HistoryPage;
import com.digitechgenai.finflow.ledger.application.LedgerService;

/**
 * Read access to accounts. Every method that takes an account or customer ID is guarded by
 * {@link AccountAccessPolicy}; the guard sits here, on the service, so that every entry point
 * (today a REST controller; tomorrow perhaps a batch export) gets the same rule.
 */
@Service
public class AccountQueries {

    private final AccountRepository accounts;
    private final LedgerService ledger;

    AccountQueries(AccountRepository accounts, LedgerService ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    /** The caller's own accounts: the customer ID comes from the token, never from the request. */
    @Transactional(readOnly = true)
    public List<Account> accountsOf(UUID ownCustomerId) {
        return accounts.findByCustomerIdOrderByAccountNumber(ownCustomerId);
    }

    @PreAuthorize("@accountAccess.canViewAccount(#accountId)")
    @HandleAuthorizationDenied(handlerClass = NotFoundOnDenial.Account.class)
    @Transactional(readOnly = true)
    public Account account(UUID accountId) {
        return accounts.findById(accountId).orElseThrow(() -> new AccountNotFoundException(accountId));
    }

    @PreAuthorize("@accountAccess.canViewHistory(#accountId)")
    @HandleAuthorizationDenied(handlerClass = NotFoundOnDenial.Account.class)
    public HistoryPage history(UUID accountId, String cursor, int size) {
        return ledger.history(accountId, cursor, size);
    }

    @PreAuthorize("@accountAccess.canServeCustomer(#customerId)")
    @HandleAuthorizationDenied(handlerClass = NotFoundOnDenial.Customer.class)
    @Transactional(readOnly = true)
    public List<Account> accountsForTeller(UUID customerId) {
        return accounts.findByCustomerIdOrderByAccountNumber(customerId);
    }
}
