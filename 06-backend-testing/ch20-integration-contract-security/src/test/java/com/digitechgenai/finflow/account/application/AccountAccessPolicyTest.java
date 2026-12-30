package com.digitechgenai.finflow.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.digitechgenai.finflow.account.application.AccountOwners.Owner;
import com.digitechgenai.finflow.account.domain.AccountNotFoundException;
import com.digitechgenai.finflow.audit.application.AuditAction;
import com.digitechgenai.finflow.audit.application.AuditLog;
import com.digitechgenai.finflow.audit.application.AuditOutcome;
import com.digitechgenai.finflow.audit.application.AuditTarget;
import com.digitechgenai.finflow.shared.web.Caller;

/**
 * Chapter 18: AccountAccessPolicy's rules without Spring or a database. Account ownership comes from
 * an in-memory fake; the audit log is a Mockito mock, because what the policy tells it is part of
 * the behaviour under test.
 */
@ExtendWith(MockitoExtension.class)
class AccountAccessPolicyTest {

    private static final UUID ASHA = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID BEN = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID ASHA_USD = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001");
    private static final UUID BEN_USD = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");
    private static final UUID MISSING = UUID.fromString("99999999-9999-4999-8999-999999999999");

    private static final Caller ASHA_CALLER = new Caller.Customer("asha-subject", ASHA);
    private static final Caller TINA_EAST = new Caller.Teller("tina-subject", Set.of("BR-EAST"));
    private static final Caller ADAM = new Caller.Admin("adam-subject");

    @Mock
    AuditLog audit;

    private final FakeAccountOwners owners = new FakeAccountOwners();
    private Caller caller;
    private AccountAccessPolicy policy;

    @BeforeEach
    void seed() {
        owners.account(ASHA_USD, ASHA, "BR-EAST");
        owners.account(BEN_USD, BEN, "BR-WEST");
        policy = new AccountAccessPolicy(owners, () -> caller, audit);   // CallerContext as a lambda
    }

    @Nested
    class ViewingAnAccount {

        @ParameterizedTest(name = "{0} viewing {1} -> {2} ({3})")
        @CsvSource({
                "asha,  ASHA_USD, true,  ",
                "asha,  BEN_USD,  false, NOT_OWNER",
                "asha,  MISSING,  false, NOT_FOUND",
                "tina,  ASHA_USD, true,  ",
                "tina,  BEN_USD,  false, OUTSIDE_BRANCH",
                "tina,  MISSING,  false, NOT_FOUND",
                "adam,  ASHA_USD, false, ROLE_NOT_ALLOWED",
                "adam,  MISSING,  false, ROLE_NOT_ALLOWED",
        })
        void decisionTable(String who, String account, boolean allowed, String reason) {
            caller = callerNamed(who);
            UUID accountId = accountNamed(account);

            assertThat(policy.canViewAccount(accountId)).isEqualTo(allowed);
            if (!allowed) {
                // The caller only learns "no"; the audit trail keeps the real reason.
                verify(audit).record(AuditAction.ACCOUNT_VIEWED, AuditTarget.ACCOUNT, accountId, AuditOutcome.DENIED,
                        Map.of("role", caller.role(), "reason", reason));
            }
        }

        @Test
        void aCustomersOwnReadIsNotAudited() {
            caller = ASHA_CALLER;

            policy.canViewAccount(ASHA_USD);

            verifyNoInteractions(audit);
        }

        @Test
        void aDenialIsAuditedWithTheRealReason() {
            caller = ASHA_CALLER;

            policy.canViewAccount(BEN_USD);

            verify(audit).record(AuditAction.ACCOUNT_VIEWED, AuditTarget.ACCOUNT, BEN_USD, AuditOutcome.DENIED,
                    Map.of("role", "CUSTOMER", "reason", "NOT_OWNER"));
        }

        @Test
        void aTellersReadIsAuditedWithTheBranchThatAllowedIt() {
            caller = TINA_EAST;

            // Chapter 18: PIT showed the answer itself was never checked here; only the audit call was.
            assertThat(policy.canViewHistory(ASHA_USD)).isTrue();
            assertThat(policy.canViewHistory(BEN_USD)).isFalse();

            verify(audit).record(AuditAction.ACCOUNT_HISTORY_VIEWED, AuditTarget.ACCOUNT, ASHA_USD,
                    AuditOutcome.SUCCEEDED, Map.of("role", "TELLER", "branch", "BR-EAST"));
        }

        @Test
        void aTellerWithSeveralBranchesSeesAllOfThem() {
            caller = new Caller.Teller("multi-branch", Set.of("BR-EAST", "BR-WEST"));

            assertThat(policy.canViewAccount(ASHA_USD)).isTrue();
            assertThat(policy.canViewAccount(BEN_USD)).isTrue();
        }
    }

    @Nested
    class ServingACustomer {

        @Test
        void aTellerMayServeACustomerOfTheirBranchOnly() {
            caller = TINA_EAST;

            assertThat(policy.canServeCustomer(ASHA)).isTrue();
            assertThat(policy.canServeCustomer(BEN)).isFalse();
            verify(audit).record(AuditAction.CUSTOMER_ACCOUNTS_VIEWED, AuditTarget.CUSTOMER, BEN, AuditOutcome.DENIED,
                    Map.of("role", "TELLER", "reason", "OUTSIDE_BRANCH"));
        }
    }

    @Nested
    class TheTransferPath {

        @Test
        void theOwnerPassesSilently() {
            policy.requireTransferSource(ASHA_USD, ASHA);

            verifyNoInteractions(audit);
        }

        @Test
        void someoneElsesAccountIsNotFoundAndAudited() {
            assertThatThrownBy(() -> policy.requireTransferSource(BEN_USD, ASHA))
                    .isInstanceOf(AccountNotFoundException.class);

            verify(audit).record(AuditAction.TRANSFER_REQUESTED, AuditTarget.ACCOUNT, BEN_USD, AuditOutcome.DENIED,
                    Map.of("role", "CUSTOMER", "reason", "NOT_OWNER"));
        }

        @Test
        void aMissingAccountLooksTheSameToTheCaller() {
            assertThatThrownBy(() -> policy.requireTransferSource(MISSING, ASHA))
                    .isInstanceOf(AccountNotFoundException.class);

            verify(audit).record(AuditAction.TRANSFER_REQUESTED, AuditTarget.ACCOUNT, MISSING, AuditOutcome.DENIED,
                    Map.of("role", "CUSTOMER", "reason", "NOT_FOUND"));
        }
    }

    private static Caller callerNamed(String who) {
        return switch (who) {
            case "asha" -> ASHA_CALLER;
            case "tina" -> TINA_EAST;
            case "adam" -> ADAM;
            default -> throw new IllegalArgumentException(who);
        };
    }

    private static UUID accountNamed(String name) {
        return switch (name) {
            case "ASHA_USD" -> ASHA_USD;
            case "BEN_USD" -> BEN_USD;
            case "MISSING" -> MISSING;
            default -> throw new IllegalArgumentException(name);
        };
    }

    /** A fake, not a mock: real behaviour (a map lookup), no expectations, no knowledge of SQL. */
    private static final class FakeAccountOwners implements AccountOwners {

        private final Map<UUID, Owner> accounts = new HashMap<>();
        private final Map<UUID, Owner> customers = new HashMap<>();

        void account(UUID accountId, UUID customerId, String branch) {
            Owner owner = new Owner(customerId, branch);
            accounts.put(accountId, owner);
            customers.put(customerId, owner);
        }

        @Override
        public Optional<Owner> ofAccount(UUID accountId) {
            return Optional.ofNullable(accounts.get(accountId));
        }

        @Override
        public Optional<Owner> customer(UUID customerId) {
            return Optional.ofNullable(customers.get(customerId));
        }
    }
}
