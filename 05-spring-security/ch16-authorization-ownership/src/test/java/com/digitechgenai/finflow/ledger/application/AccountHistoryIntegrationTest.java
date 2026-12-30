package com.digitechgenai.finflow.ledger.application;

import static com.digitechgenai.finflow.FinflowTestData.ASHA_USD;
import static com.digitechgenai.finflow.FinflowTestData.BEN_USD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.digitechgenai.finflow.risk.client.RiskCheckStubConfig;
import com.digitechgenai.finflow.FinflowTestData;
import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;
import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.transfer.application.TransferService;

/** Scenarios 4 and 9: account history that stays fast and correct as the ledger grows. */
@SpringBootTest
@Import({ PostgresTestcontainersConfig.class, RiskCheckStubConfig.class })
@ActiveProfiles("test")
class AccountHistoryIntegrationTest {

    @Autowired
    LedgerService ledger;

    @Autowired
    TransferService transfers;

    @Autowired
    EntityManager entityManager;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetData() {
        FinflowTestData.reset(jdbc);
    }

    @Test
    void keysetPagesReturnEveryEntryOnceNewestFirst() {
        List<UUID> created = makeTransfers(7); // alternating directions, $1.00 to $7.00

        List<AccountTransaction> seen = new ArrayList<>();
        HistoryPage page = ledger.history(ASHA_USD, null, 3);
        List<Integer> pageSizes = new ArrayList<>();
        while (true) {
            seen.addAll(page.items());
            pageSizes.add(page.items().size());
            if (page.nextCursor() == null) {
                break;
            }
            page = ledger.history(ASHA_USD, page.nextCursor(), 3);
        }

        assertThat(pageSizes).containsExactly(3, 3, 1);
        assertThat(seen).extracting(AccountTransaction::transferId).containsExactlyElementsOf(created.reversed());
        assertThat(seen).extracting(AccountTransaction::counterpartyAccountId).containsOnly(BEN_USD);
        assertThat(seen.getFirst().direction()).isEqualTo(EntryDirection.DEBIT);   // the 7th: Asha -> Ben
        assertThat(seen.getFirst().money()).isEqualTo(Money.of("7.00", "USD"));
        assertThat(seen.get(1).direction()).isEqualTo(EntryDirection.CREDIT);      // the 6th: Ben -> Asha
    }

    @Test
    void aNewTransferBetweenPageRequestsDoesNotShiftKeysetPagesButDoesShiftOffsetPages() {
        makeTransfers(6);
        HistoryPage first = ledger.history(ASHA_USD, null, 3);
        List<UUID> firstOffsetPage = offsetPage(0, 3);

        FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, Money.of("0.50", "USD"), "arrives while the user reads page 1");

        HistoryPage second = ledger.history(ASHA_USD, first.nextCursor(), 3);
        List<UUID> secondOffsetPage = offsetPage(3, 3);

        List<UUID> firstIds = first.items().stream().map(AccountTransaction::entryId).toList();
        assertThat(second.items()).extracting(AccountTransaction::entryId).doesNotContainAnyElementsOf(firstIds);
        // OFFSET 3 now starts one row earlier: the last row of page 1 is shown again.
        assertThat(secondOffsetPage.getFirst()).isEqualTo(firstOffsetPage.getLast());
    }

    @Test
    void loadingTheCounterpartyPerRowIsAnNPlusOneTheJoinedQueryIsOneStatement() {
        makeTransfers(10);
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);

        statistics.clear();
        readOnly.executeWithoutResult(status -> {
            List<LedgerEntry> entries = entityManager.createQuery("""
                    select e from LedgerEntry e where e.accountId = :accountId
                    order by e.createdAt desc, e.id desc""", LedgerEntry.class)
                    .setParameter("accountId", ASHA_USD)
                    .setMaxResults(10)
                    .getResultList();
            for (LedgerEntry entry : entries) { // one more query per row: the "N"
                entityManager.createQuery("""
                        select o.accountId from LedgerEntry o
                        where o.transferId = :transferId and o.id <> :entryId""", UUID.class)
                        .setParameter("transferId", entry.transferId())
                        .setParameter("entryId", entry.id())
                        .getSingleResult();
            }
        });
        long naive = statistics.getPrepareStatementCount();

        statistics.clear();
        HistoryPage page = ledger.history(ASHA_USD, null, 10);
        long joined = statistics.getPrepareStatementCount();

        System.out.printf("History of 10 rows: %d statements per-row, %d statement joined%n", naive, joined);
        assertThat(page.items()).hasSize(10);
        assertThat(naive).isEqualTo(11);
        assertThat(joined).isEqualTo(1);
    }

    @Test
    void pageSizeAndCursorAreValidated() {
        assertThatThrownBy(() -> ledger.history(ASHA_USD, null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ledger.history(ASHA_USD, null, 101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ledger.history(ASHA_USD, "garbage!", 10))
                .isInstanceOf(InvalidHistoryCursorException.class);
    }

    /** Transfers $1.00, $2.00, ... alternating Asha -> Ben and Ben -> Asha. Returns transfer IDs, oldest first. */
    private List<UUID> makeTransfers(int count) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Money amount = Money.of(i + ".00", "USD");
            boolean fromAsha = i % 2 == 1;
            ids.add(fromAsha
                    ? FinflowTestData.transfer(transfers, ASHA_USD, BEN_USD, amount, "#" + i).id()
                    : FinflowTestData.transfer(transfers, BEN_USD, ASHA_USD, amount, "#" + i).id());
        }
        return ids;
    }

    private List<UUID> offsetPage(int offset, int size) {
        return jdbc.queryForList("""
                select id from ledger_entry where account_id = ?
                order by created_at desc, id desc offset ? limit ?""", UUID.class, ASHA_USD, offset, size);
    }
}
