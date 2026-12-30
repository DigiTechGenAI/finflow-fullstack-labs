package com.digitechgenai.finflow.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.digitechgenai.finflow.account.application.AccountService.TransferParties;
import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.account.domain.DestinationAccountInvalidException;
import com.digitechgenai.finflow.account.persistence.AccountRepository;
import com.digitechgenai.finflow.shared.money.Money;

/**
 * Chapter 18, scenario 2 at unit level: what AccountService.lockForTransfer does with the rows the
 * database returns. The ORDER in which PostgreSQL takes the row locks comes from the query's
 * {@code order by a.id} and can only be proved against PostgreSQL: AccountLockingIntegrationTest
 * and TransferApiIntegrationTest do that. This test proves the part that is plain Java.
 */
@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    // Fixed IDs. PostgreSQL compares uuids byte by byte, unsigned: LOW comes first. Java's UUID.compareTo
    // compares signed longs and puts HIGH (f...) first. The lock order must therefore come from the
    // database's "order by", never from sorting in Java (Chapter 18, section 18.5.6).
    private static final UUID LOW = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID HIGH = UUID.fromString("f0000000-0000-4000-8000-000000000002");
    private static final UUID OWNER = UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Mock
    AccountRepository accounts;

    @Mock
    AccountAccessPolicy access;

    private AccountService service() {
        return new AccountService(accounts, access);
    }

    private static Account account(UUID id) {
        return new Account(id, OWNER, "FF-" + id.toString().substring(0, 4), Money.of("100.00", "USD"),
                AccountStatus.ACTIVE);
    }

    @Test
    void bothAccountsAreLockedInOneQueryWhateverTheDirection() {
        // HIGH -> LOW: the database hands the rows back in ID order, LOW first.
        when(accounts.lockAllByIdOrdered(List.of(HIGH, LOW))).thenReturn(List.of(account(LOW), account(HIGH)));

        TransferParties parties = service().lockForTransfer(HIGH, LOW);

        // Roles come from the IDs, not from the position in the result.
        assertThat(parties.source().id()).isEqualTo(HIGH);
        assertThat(parties.destination().id()).isEqualTo(LOW);
        // One query for both rows: two separate lock calls in "source, destination" order
        // would be exactly the A->B / B->A deadlock that Chapter 12 removed.
        verify(accounts).lockAllByIdOrdered(List.of(HIGH, LOW));
        verifyNoMoreInteractions(accounts);
    }

    @Test
    void aMissingSourceIsNotFound() {
        when(accounts.lockAllByIdOrdered(List.of(LOW, HIGH))).thenReturn(List.of(account(HIGH)));

        assertThatThrownBy(() -> service().lockForTransfer(LOW, HIGH)).isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void aMissingDestinationIsAnInvalidDestination() {
        when(accounts.lockAllByIdOrdered(List.of(LOW, HIGH))).thenReturn(List.of(account(LOW)));

        assertThatThrownBy(() -> service().lockForTransfer(LOW, HIGH))
                .isInstanceOf(DestinationAccountInvalidException.class);
    }

    @Test
    void ownershipIsDecidedByTheAccessPolicy() {
        service().requireOwnership(LOW, OWNER);

        verify(access).requireTransferSource(LOW, OWNER);
    }
}
