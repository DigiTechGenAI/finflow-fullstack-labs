package com.digitechgenai.finflow.ledger.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.ledger.domain.LedgerEntry;
import com.digitechgenai.finflow.ledger.persistence.LedgerEntryRepository;
import com.digitechgenai.finflow.shared.money.Money;

@Service
public class LedgerService {

    public static final int MAX_PAGE_SIZE = 100;

    private final LedgerEntryRepository entries;

    public LedgerService(LedgerEntryRepository entries) {
        this.entries = entries;
    }

    /** Records a balanced DEBIT/CREDIT pair inside the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTransfer(UUID transferId, UUID sourceAccountId, UUID destinationAccountId,
            Money amount, Instant at) {
        entries.saveAll(List.of(
                LedgerEntry.debit(transferId, sourceAccountId, amount, at),
                LedgerEntry.credit(transferId, destinationAccountId, amount, at)));
    }

    /**
     * An account's history, newest first, using keyset pagination.
     *
     * @param cursor null for the first page, otherwise the {@code nextCursor} of the previous page
     * @param size   1 to {@value #MAX_PAGE_SIZE}
     */
    @Transactional(readOnly = true)
    public HistoryPage history(UUID accountId, String cursor, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        Limit oneMore = Limit.of(size + 1); // the extra row tells us whether another page exists
        List<AccountTransaction> rows;
        if (cursor == null) {
            rows = entries.findHistory(accountId, oneMore);
        } else {
            HistoryCursor position = HistoryCursor.decode(cursor);
            rows = entries.findHistoryBefore(accountId, position.createdAt(), position.entryId(), oneMore);
        }
        if (rows.size() <= size) {
            return new HistoryPage(rows, null);
        }
        List<AccountTransaction> page = rows.subList(0, size);
        return new HistoryPage(List.copyOf(page), page.get(size - 1).cursor().encode());
    }
}
