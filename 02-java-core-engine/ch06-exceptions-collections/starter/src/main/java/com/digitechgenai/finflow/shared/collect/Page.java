package com.digitechgenai.finflow.shared.collect;

import java.util.List;

/**
 * One page of results. {@code nextCursor} is opaque to callers and null on the last page.
 * Chapter 20 has two non-generic versions of this record, {@code HistoryPage} and {@code AuditPage}.
 */
@SuppressWarnings("rawtypes")
public record Page<T>(List items, String nextCursor) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public Page {
        // STARTER: keeps whatever list it was given
    }

    public boolean hasMore() {
        return nextCursor != null;
    }

    /** Checks a requested page size against the same limits as the Chapter 20 API. */
    public static int checkSize(int size) {
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_SIZE);
        }
        return size;
    }
}
