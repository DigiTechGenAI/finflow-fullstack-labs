package com.digitechgenai.finflow.shared.error;

import com.digitechgenai.finflow.account.domain.AccountClosedException;
import com.digitechgenai.finflow.account.domain.AccountNotActiveException;
import com.digitechgenai.finflow.account.domain.AccountNotEmptyException;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.account.domain.CurrencyMismatchException;
import com.digitechgenai.finflow.account.domain.InsufficientFundsException;
import com.digitechgenai.finflow.transfer.domain.SameAccountTransferException;
import org.junit.jupiter.api.Test;

import java.util.Currency;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionHierarchyTest {

    private static final UUID ID = UUID.fromString("a0000000-0000-0000-0000-000000000001");

    private static final List<BusinessRuleViolationException> RULES = List.of(
            new InsufficientFundsException(ID),
            new AccountNotActiveException(ID, AccountStatus.FROZEN),
            new CurrencyMismatchException(ID, Currency.getInstance("USD"), Currency.getInstance("EUR")),
            new AccountClosedException(ID),
            new AccountNotEmptyException(ID),
            new SameAccountTransferException());

    @Test
    void everyRuleHasAUniqueStableCode() {
        Set<String> codes = new HashSet<>();
        for (BusinessRuleViolationException rule : RULES) {
            assertThat(rule.code()).as(rule.getClass().getSimpleName()).matches("[a-z]+(-[a-z]+)*");
            assertThat(codes.add(rule.code())).as("duplicate code " + rule.code()).isTrue();
        }
        assertThat(codes).containsExactlyInAnyOrder("insufficient-funds", "account-not-active", "currency-mismatch",
                "account-closed", "account-not-empty", "same-account-transfer");
    }

    @Test
    void notFoundIsItsOwnFamily() {
        ResourceNotFoundException notFound = new AccountNotFoundException(ID);
        assertThat(notFound.code()).isEqualTo("account-not-found");
        assertThat(notFound).isNotInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void bothFamiliesAreUncheckedAndNoMessageContainsAnAmount() {
        for (RuntimeException exception : RULES) {
            assertThat(exception.getMessage()).doesNotContainPattern("\\d+\\.\\d{2}");
        }
        assertThat(RuntimeException.class).isAssignableFrom(BusinessRuleViolationException.class);
        assertThat(RuntimeException.class).isAssignableFrom(ResourceNotFoundException.class);
    }
}
