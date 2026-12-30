package com.digitechgenai.finflow.audit.application;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Audit search for administrators: newest first, keyset-paginated like the account history. */
@Service
public class AuditQueries {

    public static final int MAX_PAGE_SIZE = 100;
    private static final TypeReference<Map<String, Object>> METADATA = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final AuditLog audit;

    AuditQueries(JdbcClient jdbc, JsonMapper json, AuditLog audit) {
        this.jdbc = jdbc;
        this.json = json;
        this.audit = audit;
    }

    /**
     * The URL rule already limits /api/v1/admin/** to ADMIN. This annotation repeats it where the
     * data is: a second entry point (a scheduled export, a new controller) cannot forget it.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AuditPage search(AuditSearch search, String cursor, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        // Every value is a bind parameter; only fixed SQL fragments are concatenated.
        StringBuilder sql = new StringBuilder("""
                select id, occurred_at, actor, action, target_type, target_id, outcome, correlation_id,
                       metadata::text as metadata
                from audit_event where true""");
        Map<String, Object> params = new LinkedHashMap<>();
        if (search.actor() != null) {
            sql.append(" and actor = :actor");
            params.put("actor", search.actor());
        }
        if (search.targetId() != null) {
            sql.append(" and target_id = :targetId");
            params.put("targetId", search.targetId());
        }
        if (search.from() != null) {
            sql.append(" and occurred_at >= :from");
            params.put("from", utc(search.from()));
        }
        if (search.to() != null) {
            sql.append(" and occurred_at < :to");
            params.put("to", utc(search.to()));
        }
        if (cursor != null) {
            Position position = Position.decode(cursor);
            sql.append(" and (occurred_at, id) < (:cursorAt, :cursorId)");
            params.put("cursorAt", utc(position.occurredAt()));
            params.put("cursorId", position.id());
        }
        sql.append(" order by occurred_at desc, id desc limit :limit");
        params.put("limit", size + 1);

        List<AuditEvent> rows = new ArrayList<>(jdbc.sql(sql.toString()).params(params)
                .query((rs, n) -> map(rs)).list());
        String next = null;
        if (rows.size() > size) {
            rows = rows.subList(0, size);
            AuditEvent last = rows.get(size - 1);
            next = new Position(last.occurredAt(), last.id()).encode();
        }
        // Reading the audit trail is itself an administrative action. Recorded after the query,
        // so a search never finds its own record on the first page.
        audit.record(AuditAction.AUDIT_SEARCHED, AuditTarget.AUDIT_LOG, "audit_event", AuditOutcome.SUCCEEDED,
                Map.of("resultCount", rows.size()));
        return new AuditPage(List.copyOf(rows), next);
    }

    private AuditEvent map(ResultSet rs) throws SQLException {
        return new AuditEvent(rs.getObject("id", UUID.class),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                rs.getString("actor"), rs.getString("action"), rs.getString("target_type"),
                rs.getString("target_id"), rs.getString("outcome"), rs.getString("correlation_id"),
                json.readValue(rs.getString("metadata"), METADATA));
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    record Position(Instant occurredAt, UUID id) {

        String encode() {
            String raw = occurredAt + "|" + id;
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        static Position decode(String encoded) {
            try {
                String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
                int separator = raw.indexOf('|');
                if (separator < 0) {
                    throw new InvalidAuditCursorException();
                }
                return new Position(Instant.parse(raw.substring(0, separator)),
                        UUID.fromString(raw.substring(separator + 1)));
            } catch (IllegalArgumentException | DateTimeParseException ex) {
                throw new InvalidAuditCursorException();
            }
        }
    }
}
