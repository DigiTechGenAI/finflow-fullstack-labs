package com.digitechgenai.finflow.ledger.persistence;

import static com.digitechgenai.finflow.FinflowTestData.ASHA;
import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;

import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.ledger.application.AccountTransaction;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.money.Money;

/**
 * Chapter 19, scenario 4 at repository level: the two keyset queries of LedgerEntryRepository against
 * real PostgreSQL (Flyway migrations, Hibernate "validate"). A JPA slice: repositories, entities,
 * Flyway and the DataSource, but no web layer, no services, no security.
 */
@DataJpaTest
@Import(PostgresTestcontainersConfig.class)
class LedgerEntryRepositoryIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-15T09:00:00Z");

    @Autowired
    LedgerEntryRepository entries;

    @Autowired
    TestEntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        FinflowTestData.reset(jdbc);
    }

    /** One transfer row (the ledger's foreign key) and its two entries, at the given time. */
    private UUID transferAt(Instant at, String amount) {
        UUID transferId = UUID.randomUUID();   // test data only; assertions never print it
        jdbc.update("""
                insert into transfer (id, source_account_id, destination_account_id, amount, currency, status,
                                      created_at, initiated_by, idempotency_key, request_fingerprint)
                values (?, ?, ?, ?, 'USD', 'COMPLETED', ?, ?, ?, 'fp')""",
                transferId, ASHA_USD, BEN_USD, new java.math.BigDecimal(amount),
                java.sql.Timestamp.from(at), ASHA, transferId.toString());
        em.persist(LedgerEntry.debit(transferId, ASHA_USD, Money.of(amount, "USD"), at));
        em.persist(LedgerEntry.credit(transferId, BEN_USD, Money.of(amount, "USD"), at));
        return transferId;
    }

    private List<AccountTransaction> allPages(UUID accountId, int size) {
        List<AccountTransaction> all = new ArrayList<>();
        List<AccountTransaction> page = entries.findHistory(accountId, Limit.of(size));
        while (!page.isEmpty()) {
            all.addAll(page);
            AccountTransaction last = page.getLast();
            page = entries.findHistoryBefore(accountId, last.createdAt(), last.entryId(), Limit.of(size));
        }
        return all;
    }

    @Test
    void keysetPagesReturnEveryEntryOnceNewestFirst() {
        for (int i = 0; i < 7; i++) {
            transferAt(T0.plus(i, ChronoUnit.MINUTES), "1.00");
        }
        em.flush();
        em.clear();

        List<AccountTransaction> all = allPages(ASHA_USD, 3);   // pages of 3, 3, 1

        assertThat(all).hasSize(7);
        assertThat(all).extracting(AccountTransaction::entryId).doesNotHaveDuplicates();
        assertThat(all).extracting(AccountTransaction::createdAt).isSortedAccordingTo((a, b) -> b.compareTo(a));
        assertThat(all).allSatisfy(row -> assertThat(row.counterpartyAccountId()).isEqualTo(BEN_USD));
    }

    @Test
    void entriesWithTheSameTimestampAreSplitAcrossPagesWithoutLossOrRepeat() {
        // Five transfers in the same microsecond: only the id tie-break orders them.
        for (int i = 0; i < 5; i++) {
            transferAt(T0, "2.00");
        }
        em.flush();
        em.clear();

        List<AccountTransaction> all = allPages(ASHA_USD, 2);

        assertThat(all).hasSize(5);
        assertThat(all).extracting(AccountTransaction::entryId).doesNotHaveDuplicates();
        // Same order as PostgreSQL's own "order by id desc", which compares uuids as unsigned bytes.
        List<UUID> expected = jdbc.queryForList(
                "select id from ledger_entry where account_id = ? order by id desc", UUID.class, ASHA_USD);
        assertThat(all).extracting(AccountTransaction::entryId).containsExactlyElementsOf(expected);
    }

    @Test
    void timestampsAreKeptToTheMicrosecond() {
        Instant withNanos = Instant.parse("2026-12-15T09:00:00.123456789Z");
        transferAt(withNanos, "3.00");
        em.flush();
        em.clear();

        AccountTransaction row = entries.findHistory(ASHA_USD, Limit.of(1)).getFirst();

        // timestamptz keeps microseconds, and the extra nanoseconds were ROUNDED (…456789 -> …457), not
        // truncated. Java's truncatedTo(MICROS) would give …456. That is why Chapter 13 truncates in Java
        // BEFORE saving: then the first response and every replay read back the same instant.
        assertThat(row.createdAt()).isEqualTo(Instant.parse("2026-12-15T09:00:00.123457Z"));
        assertThat(withNanos.truncatedTo(ChronoUnit.MICROS)).isEqualTo(Instant.parse("2026-12-15T09:00:00.123456Z"));
    }

    @Test
    void anAccountWithNoEntriesHasAnEmptyHistory() {
        assertThat(entries.findHistory(ASHA_USD, Limit.of(20))).isEmpty();
    }
}
