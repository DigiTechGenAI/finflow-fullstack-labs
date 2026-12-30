package com.digitechgenai.finflow.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.digitechgenai.finflow.audit.application.AuditQueries.Position;

/**
 * Chapter 18: the audit search rules that need no database. The SQL itself, the filters and the
 * ADMIN-only rule are covered by AdminIntegrationTest against PostgreSQL.
 */
@ExtendWith(MockitoExtension.class)
class AuditQueriesTest {

    private static final Instant AT = Instant.parse("2026-12-08T10:15:30.123456Z");
    private static final UUID ID = UUID.fromString("cccccccc-0000-4000-8000-000000000001");

    // JdbcClient is not ours, so it is never stubbed: it is only checked to be untouched.
    @Mock
    JdbcClient jdbc;

    @Mock
    AuditLog audit;

    @Test
    void aCursorSurvivesTheRoundTripWithMicroseconds() {
        String cursor = new Position(AT, ID).encode();

        assertThat(Position.decode(cursor)).isEqualTo(new Position(AT, ID));
        assertThat(cursor).matches("[A-Za-z0-9_-]+");   // URL-safe, no padding: no escaping in ?cursor=
    }

    @ParameterizedTest(name = "\"{0}\" is refused")
    @ValueSource(strings = {
            "not base64 at all!",
            "2026-12-08T10:15:30Z",                                    // no separator
            "yesterday|cccccccc-0000-4000-8000-000000000001",           // bad time
            "2026-12-08T10:15:30Z|not-a-uuid",                          // bad id
            "",
    })
    void aCursorTheServerDidNotIssueIsRefused(String raw) {
        String cursor = raw.equals("not base64 at all!") ? raw
                : Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> Position.decode(cursor)).isInstanceOf(InvalidAuditCursorException.class);
    }

    @ParameterizedTest(name = "size {0} is refused")
    @ValueSource(ints = { -1, 0, AuditQueries.MAX_PAGE_SIZE + 1 })
    void aPageSizeOutsideTheLimitsIsRefusedBeforeAnyQuery(int size) {
        AuditQueries queries = new AuditQueries(jdbc, null, audit);   // JSON is never reached on this path

        assertThatThrownBy(() -> queries.search(new AuditSearch(null, null, null, null), null, size))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("size must be between 1 and 100");
        verifyNoInteractions(jdbc, audit);
    }
}
