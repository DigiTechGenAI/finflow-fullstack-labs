package com.digitechgenai.finflow.ledger.application;

import java.util.List;

/** One page of history. {@code nextCursor} is null on the last page. */
public record HistoryPage(List<AccountTransaction> items, String nextCursor) {
}
