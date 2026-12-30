package com.digitechgenai.finflow.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class HistoryCursorTest {

    @Test
    void aCursorSurvivesTheRoundTripWithMicrosecondPrecision() {
        HistoryCursor cursor = new HistoryCursor(Instant.parse("2026-12-08T10:15:30.123456Z"),
                UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));

        String encoded = cursor.encode();

        assertThat(encoded).doesNotContain("=", "+", "/");
        assertThat(HistoryCursor.decode(encoded)).isEqualTo(cursor);
    }

    @Test
    void tamperedOrInventedCursorsAreRejected() {
        assertThatThrownBy(() -> HistoryCursor.decode("not-a-cursor!"))
                .isInstanceOf(InvalidHistoryCursorException.class);
        assertThatThrownBy(() -> HistoryCursor.decode("MjAyNi0xMi0wOA")) // "2026-12-08", no separator
                .isInstanceOf(InvalidHistoryCursorException.class);
    }
}
