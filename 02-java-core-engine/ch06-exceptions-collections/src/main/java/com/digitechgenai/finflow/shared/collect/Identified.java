package com.digitechgenai.finflow.shared.collect;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Something with an identifier of type {@code K}. */
public interface Identified<K> {

    K id();

    /**
     * Indexes items by their identifier, keeping their order. Duplicate identifiers are rejected rather
     * than letting the later item silently replace the earlier one.
     *
     * @param <K> the identifier type; it must have proper {@code equals} and {@code hashCode}
     * @param <T> the item type: anything identified by a {@code K}
     */
    static <K, T extends Identified<K>> Map<K, T> indexById(Collection<? extends T> items) {
        Map<K, T> index = new LinkedHashMap<>();
        for (T item : items) {
            K id = Objects.requireNonNull(item.id(), "id");
            if (index.putIfAbsent(id, item) != null) {
                throw new IllegalArgumentException("Duplicate identifier: " + id);
            }
        }
        return index;
    }
}
