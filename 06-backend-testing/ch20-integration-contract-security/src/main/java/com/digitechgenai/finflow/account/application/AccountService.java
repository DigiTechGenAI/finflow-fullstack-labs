package com.digitechgenai.finflow.account.application;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.DestinationAccountInvalidException;
import com.digitechgenai.finflow.account.persistence.AccountRepository;

/**
 * The account module's public entry point for other modules. The transfer module never
 * touches {@link AccountRepository} directly.
 */
@Service
public class AccountService {

    private final AccountRepository accounts;
    private final AccountAccessPolicy access;

    public AccountService(AccountRepository accounts, AccountAccessPolicy access) {
        this.accounts = accounts;
        this.access = access;
    }

    /** Throws 404 when the account is missing or owned by someone else (audited since Chapter 16). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOwnership(UUID accountId, UUID customerId) {
        access.requireTransferSource(accountId, customerId);
    }

    /**
     * Locks source and destination rows until the surrounding transaction ends.
     * Must run inside an existing transaction: a lock released at the end of this
     * method would protect nothing.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TransferParties lockForTransfer(UUID sourceId, UUID destinationId) {
        List<Account> locked = accounts.lockAllByIdOrdered(List.of(sourceId, destinationId));
        Account source = find(locked, sourceId);
        if (source == null) {
            throw new AccountNotFoundException(sourceId);
        }
        Account destination = find(locked, destinationId);
        if (destination == null) {
            throw new DestinationAccountInvalidException(destinationId);
        }
        return new TransferParties(source, destination);
    }

    private static Account find(List<Account> accounts, UUID id) {
        return accounts.stream().filter(a -> a.id().equals(id)).findFirst().orElse(null);
    }

    public record TransferParties(Account source, Account destination) {
    }
}
