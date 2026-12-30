package com.digitechgenai.finflow.account.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.digitechgenai.finflow.ledger.application.AccountTransaction;
import com.digitechgenai.finflow.ledger.application.HistoryPage;

public record TransactionPageResponse(List<Item> items, String nextCursor) {

    @Schema(name = "StatementEntry")
    public record Item(UUID entryId, UUID transferId,
            @Schema(allowableValues = { "DEBIT", "CREDIT" }) String direction, String amount, String currency,
            Instant createdAt, UUID counterpartyAccountId) {

        static Item from(AccountTransaction tx) {
            return new Item(tx.entryId(), tx.transferId(), tx.direction().name(), tx.money().toPlainString(),
                    tx.currencyCode(), tx.createdAt(), tx.counterpartyAccountId());
        }
    }

    static TransactionPageResponse from(HistoryPage page) {
        return new TransactionPageResponse(page.items().stream().map(Item::from).toList(), page.nextCursor());
    }
}
