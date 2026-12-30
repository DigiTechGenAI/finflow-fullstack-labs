package com.digitechgenai.finflow.ledger.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.ledger.application.AccountTransaction;
import com.digitechgenai.finflow.ledger.application.HistoryPage;
import com.digitechgenai.finflow.ledger.application.LedgerService;

/**
 * Chapter 19, scenarios 4 and 9: guards against the two classic ways a history query gets slow.
 * <ul>
 * <li>the plan changes (the index is dropped, or the query is rewritten so it cannot use it);</li>
 * <li>the number of statements per page grows with the page size (N+1).</li>
 * </ul>
 * Neither test measures time: timings depend on the machine. Both check the shape of the work.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.digitechgenai.finflow.ledger.persistence.SqlRecorder")
@Import({ PostgresTestcontainersConfig.class, LedgerService.class })
@Transactional(propagation = Propagation.NOT_SUPPORTED)   // the seed is committed once and shared
class HistoryQueryPerformanceIntegrationTest {

    private static final int ACCOUNTS = 100;
    private static final int TRANSFERS = 100_000;   // two ledger entries each: 200,000 rows

    @Autowired
    LedgerEntryRepository entries;

    @Autowired
    LedgerService ledger;

    @Autowired
    JdbcTemplate jdbc;

    private final JsonMapper json = JsonMapper.builder().build();

    /** The account whose history the tests read; null until the class has seeded its data. */
    private static UUID account;

    @Autowired
    PlatformTransactionManager transactions;

    /**
     * 100 accounts and 100,000 transfers between neighbours, one per second: 200,000 ledger entries.
     * IDs are derived with md5(...), so every run seeds the same rows. Seeded once per class and
     * committed (the class is not transactional), then ANALYZEd so that the planner knows the volume.
     *
     * <p>Foreign-key triggers are skipped for the seed only (session_replication_role = replica, test
     * superuser): checking 300,000 references one row at a time took 35 s of a 57 s seed. The data is
     * consistent by construction, and the test proves it with an orphan count afterwards.
     */
    @BeforeEach
    void seedRealisticVolumeOnce() {
        if (account != null) {
            return;
        }
        long start = System.nanoTime();
        FinflowTestData.reset(jdbc);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.execute("set local session_replication_role = replica");
            jdbc.update("""
                    insert into account (id, customer_id, account_number, currency, status, opening_balance, balance)
                    select md5('perf-account-' || n)::uuid, ?, 'FFPERF' || lpad(n::text, 6, '0'), 'USD', 'ACTIVE',
                           1000000, 1000000
                    from generate_series(0, ?) as n""", FinflowTestData.ASHA, ACCOUNTS - 1);
            jdbc.update("""
                    insert into transfer (id, source_account_id, destination_account_id, amount, currency, status,
                                          created_at, initiated_by, idempotency_key, request_fingerprint)
                    select md5('perf-transfer-' || i)::uuid,
                           md5('perf-account-' || (i % ?))::uuid, md5('perf-account-' || ((i + 1) % ?))::uuid,
                           1.00, 'USD', 'COMPLETED', timestamptz '2026-01-01 00:00:00+00' + make_interval(secs => i),
                           ?, 'perf-' || i, 'fp'
                    from generate_series(1, ?) as i""", ACCOUNTS, ACCOUNTS, FinflowTestData.ASHA, TRANSFERS);
            jdbc.execute("""
                    insert into ledger_entry (id, transfer_id, account_id, direction, amount, currency, created_at)
                    select md5('perf-debit-' || t.idempotency_key)::uuid, t.id, t.source_account_id, 'DEBIT',
                           t.amount, t.currency, t.created_at from transfer t
                    union all
                    select md5('perf-credit-' || t.idempotency_key)::uuid, t.id, t.destination_account_id, 'CREDIT',
                           t.amount, t.currency, t.created_at from transfer t""");
        });
        jdbc.execute("analyze account, transfer, ledger_entry");
        assertThat(jdbc.queryForObject("""
                select count(*) from ledger_entry e
                left join transfer t on t.id = e.transfer_id left join account a on a.id = e.account_id
                where t.id is null or a.id is null""", Integer.class))
                .as("ledger entries pointing at nothing").isZero();
        account = jdbc.queryForObject("select md5('perf-account-42')::uuid", UUID.class);
        System.out.printf("Seeded %d ledger entries in %d ms%n",
                FinflowTestData.count(jdbc, "ledger_entry"), (System.nanoTime() - start) / 1_000_000);
    }

    @Test
    void bothHistoryQueriesWalkTheIndexAndNeverSortOrScanTheTable() {
        SqlRecorder.clear();
        List<AccountTransaction> first = entries.findHistory(account, Limit.of(21));
        AccountTransaction last = first.getLast();
        entries.findHistoryBefore(account, last.createdAt(), last.entryId(), Limit.of(21));
        List<String> sql = SqlRecorder.statements();
        assertThat(sql).hasSize(2);

        // EXPLAIN the statements exactly as Hibernate sent them, with the same parameter values.
        assertUsesTheHistoryIndex(sql.get(0), account, 21);
        assertUsesTheHistoryIndex(sql.get(1), account, java.sql.Timestamp.from(last.createdAt()), last.entryId(), 21);
    }

    private void assertUsesTheHistoryIndex(String sql, Object... parameters) {
        String plan = jdbc.queryForObject("explain (format json) " + sql, String.class, parameters);
        String readable = String.join("\n", jdbc.queryForList("explain " + sql, String.class, parameters));
        List<Map<String, String>> nodes = new ArrayList<>();
        collect(json.readTree(plan).get(0).get("Plan"), nodes);

        assertThat(nodes)
                .as("plan for%n%s%n%s", sql, readable)
                .anySatisfy(node -> assertThat(node)
                        .containsEntry("Index Name", "ix_ledger_account_created"))
                .noneSatisfy(node -> assertThat(node).containsEntry("Node Type", "Sort"))
                .noneSatisfy(node -> assertThat(node).containsEntry("Node Type", "Seq Scan"));
    }

    /** Flattens the plan tree: one map per node with the fields the assertions need. */
    private static void collect(JsonNode node, List<Map<String, String>> into) {
        into.add(Map.of(
                "Node Type", node.path("Node Type").asString(""),
                "Index Name", node.path("Index Name").asString(""),
                "Relation Name", node.path("Relation Name").asString("")));
        for (JsonNode child : node.path("Plans")) {
            collect(child, into);
        }
    }

    @ParameterizedTest(name = "page size {0}: one statement")
    @ValueSource(ints = { 1, 20, 100 })
    void aPageOfHistoryCostsOneStatementWhateverItsSize(int size) {
        SqlRecorder.clear();
        HistoryPage first = ledger.history(account, null, size);
        HistoryPage second = ledger.history(account, first.nextCursor(), size);

        assertThat(first.items()).hasSize(size);
        assertThat(second.items()).hasSize(size);
        assertThat(SqlRecorder.statements())
                .as("statements for two pages of %d rows", size)
                .hasSize(2);
    }
}
