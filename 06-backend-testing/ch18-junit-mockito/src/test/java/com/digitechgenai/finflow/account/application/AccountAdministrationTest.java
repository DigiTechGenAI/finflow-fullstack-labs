package com.digitechgenai.finflow.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountClosedException;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.account.domain.FreezeReason;
import com.digitechgenai.finflow.account.persistence.AccountRepository;
import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;
import com.digitechgenai.finflow.shared.money.Money;

/**
 * Chapter 18: freezing an account, without Spring. The {@code @PreAuthorize("hasRole('ADMIN')")} on
 * {@code freeze} is NOT exercised here (no Spring proxy): AdminIntegrationTest owns that rule.
 */
@ExtendWith(MockitoExtension.class)
class AccountAdministrationTest {

    private static final UUID ACCOUNT = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID OWNER = UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Mock
    AccountRepository accounts;

    @Mock
    AuditLog audit;

    private AccountAdministration administration() {
        return new AccountAdministration(accounts, audit);
    }

    private void accountIs(AccountStatus status) {
        when(accounts.lockAllByIdOrdered(List.of(ACCOUNT)))
                .thenReturn(List.of(new Account(ACCOUNT, OWNER, "FF-0001", Money.of("50.00", "USD"), status)));
    }

    @ParameterizedTest
    @EnumSource(FreezeReason.class)
    void anActiveAccountIsFrozenAndAuditedWithTheReasonCode(FreezeReason reason) {
        accountIs(AccountStatus.ACTIVE);

        Account frozen = administration().freeze(ACCOUNT, reason, "CASE-2026-0042");

        assertThat(frozen.status()).isEqualTo(AccountStatus.FROZEN);
        verify(audit).recordInCurrentTransaction(AuditAction.ACCOUNT_FROZEN, AuditTarget.ACCOUNT, ACCOUNT,
                AuditOutcome.SUCCEEDED, Map.of("reasonCode", reason.name(), "caseReference", "CASE-2026-0042"));
    }

    @Test
    void freezingTwiceIsRecordedAsNoChange() {
        accountIs(AccountStatus.FROZEN);

        administration().freeze(ACCOUNT, FreezeReason.SUSPECTED_FRAUD, "CASE-2026-0042");

        verify(audit).recordInCurrentTransaction(AuditAction.ACCOUNT_FROZEN, AuditTarget.ACCOUNT, ACCOUNT,
                AuditOutcome.NO_CHANGE, Map.of("reasonCode", "SUSPECTED_FRAUD", "caseReference", "CASE-2026-0042"));
    }

    @Test
    void aClosedAccountCannotBeFrozenAndNothingIsAudited() {
        accountIs(AccountStatus.CLOSED);

        assertThatThrownBy(() -> administration().freeze(ACCOUNT, FreezeReason.LEGAL_ORDER, "CASE-2026-0042"))
                .isInstanceOf(AccountClosedException.class);
        // The exception rolls the transaction back; an audit row written in it would vanish anyway.
        verifyNoInteractions(audit);
    }

    @Test
    void aMissingAccountIsNotFound() {
        when(accounts.lockAllByIdOrdered(List.of(ACCOUNT))).thenReturn(List.of());

        assertThatThrownBy(() -> administration().freeze(ACCOUNT, FreezeReason.LEGAL_ORDER, "CASE-2026-0042"))
                .isInstanceOf(AccountNotFoundException.class);
        verifyNoInteractions(audit);
    }
}
