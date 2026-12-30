package com.digitechgenai.finflow.shared.persistence;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;
import com.digitechgenai.finflow.transfer.domain.Transfer;
import com.digitechgenai.finflow.transfer.persistence.TransferRepository;

/**
 * Chapter 19: the last line of defence is the database. Each test writes a row that the Java code
 * would never produce, and checks that PostgreSQL refuses it BY NAME, so that a renamed or dropped
 * constraint fails here instead of in production.
 */
@DataJpaTest
@Import(PostgresTestcontainersConfig.class)
class DatabaseConstraintsIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransferRepository transfers;

    @BeforeEach
    void seed() {
        FinflowTestData.reset(jdbc);
    }

    /** Scenario 1: what Chapter 18 left to PostgreSQL. The constraint exists and fires. */
    @Test
    void theSameIdempotencyKeyTwiceForOneCustomerIsRefusedByTheDatabase() {
        IdempotencyKey key = IdempotencyKey.of("key-0000001");
        Money amount = Money.of("10.00", "USD");
        transfers.saveAndFlush(Transfer.completed(ASHA, key, "fp-1", ASHA_USD, BEN_USD, amount, null, NOW));

        // A second row with the same (initiated_by, idempotency_key): only a race could produce it.
        assertThatThrownBy(() -> transfers.saveAndFlush(
                Transfer.completed(ASHA, key, "fp-2", ASHA_USD, BEN_USD, amount, null, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_transfer_idempotency");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            ck_account_balance_non_negative | update account set balance = -0.01 where id = 'aaaaaaaa-0000-4000-8000-000000000001'
            ck_account_status               | update account set status = 'DORMANT' where id = 'aaaaaaaa-0000-4000-8000-000000000001'
            ck_account_opening_balance_non_negative | update account set opening_balance = -1 where id = 'aaaaaaaa-0000-4000-8000-000000000001'
            ck_transfer_amount_positive     | insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at, initiated_by, idempotency_key, request_fingerprint) values (gen_random_uuid(), 'aaaaaaaa-0000-4000-8000-000000000001', 'bbbbbbbb-0000-4000-8000-000000000001', 0, 'USD', 'COMPLETED', now(), '11111111-1111-4111-8111-111111111111', 'k-zero', 'fp')
            ck_transfer_distinct_accounts   | insert into transfer (id, source_account_id, destination_account_id, amount, currency, status, created_at, initiated_by, idempotency_key, request_fingerprint) values (gen_random_uuid(), 'aaaaaaaa-0000-4000-8000-000000000001', 'aaaaaaaa-0000-4000-8000-000000000001', 1, 'USD', 'COMPLETED', now(), '11111111-1111-4111-8111-111111111111', 'k-self', 'fp')
            ck_ledger_amount_positive       | insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at) select gen_random_uuid(), t.id, t.source_account_id, 'DEBIT', -5, 'USD', now() from transfer t limit 1
            ck_transfer_status              | update transfer set status = 'REVERSED'
            ck_ledger_direction             | insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at) select gen_random_uuid(), t.id, t.source_account_id, 'REFUND', 5, 'USD', now() from transfer t limit 1
            ck_audit_outcome                | insert into audit_event (id, occurred_at, actor, action, target_type, target_id, outcome) values (gen_random_uuid(), now(), 'system', 'ACCOUNT_FROZEN', 'ACCOUNT', 'x', 'MAYBE')
            """)
    void theDatabaseRefusesARowThatBreaksARule(String constraint, String sql) {
        insertOneTransfer();   // the ledger rows need a transfer to point to

        assertThatThrownBy(() -> jdbc.update(sql))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    /**
     * Keeps "every check constraint is tested" true: a migration that adds a check constraint fails
     * here until a row for it is added to the table above.
     */
    @Test
    void everyCheckConstraintInTheSchemaHasATestAbove() {
        List<String> inSchema = jdbc.queryForList("""
                select conname from pg_constraint c join pg_namespace n on n.oid = c.connamespace
                where c.contype = 'c' and n.nspname = current_schema() order by conname""", String.class);

        assertThat(inSchema).containsExactlyInAnyOrder(
                "ck_account_balance_non_negative", "ck_account_opening_balance_non_negative", "ck_account_status",
                "ck_audit_outcome", "ck_ledger_amount_positive", "ck_ledger_direction",
                "ck_transfer_amount_positive", "ck_transfer_distinct_accounts", "ck_transfer_status");
    }

    @Test
    void aLedgerEntryForATransferThatDoesNotExistIsRefused() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
                values (gen_random_uuid(), ?, ?, 'DEBIT', 5, 'USD', now())""", UUID.randomUUID(), ASHA_USD))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ledger_entry_transfer_id_fkey");
    }

    @Test
    void theRulesDoNotRefuseValidRows() {
        insertOneTransfer();
        jdbc.update("update account set balance = 0 where id = ?", ASHA_USD);   // zero is allowed

        assertThat(FinflowTestData.count(jdbc, "transfer")).isEqualTo(1);
        assertThat(FinflowTestData.balanceOf(jdbc, ASHA_USD)).isEqualByComparingTo("0");
    }

    private void insertOneTransfer() {
        transfers.saveAndFlush(Transfer.completed(ASHA, IdempotencyKey.of("key-seed-001"), "fp", ASHA_USD, BEN_USD,
                Money.of("1.00", "USD"), null, NOW));
    }
}
