package com.digitechgenai.finflow.audit.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.digitechgenai.finflow.shared.web.TraceIds;

import io.micrometer.tracing.Tracer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the audit trail: who (the token's subject), did what, to which record, with what
 * result, in which request (the trace ID). Metadata must never contain personal data, free text
 * typed by a user, or secrets: callers pass codes and amounts, not names or messages.
 *
 * <p>Two ways to write, and the difference matters:
 * <ul>
 * <li>{@link #record} commits on its own. Used for denials: the request then fails with a 404,
 *     and a record written in the request's transaction would be rolled back with it.</li>
 * <li>{@link #recordInCurrentTransaction} joins the caller's transaction. Used for changes
 *     (a transfer, a freeze): the record exists if and only if the change committed.</li>
 * </ul>
 */
@Component
public class AuditLog {

    static final String SYSTEM_ACTOR = "system";

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final ObjectProvider<Tracer> tracer;

    AuditLog(JdbcClient jdbc, JsonMapper json, Clock clock, ObjectProvider<Tracer> tracer) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.tracer = tracer;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditAction action, AuditTarget target, Object targetId, AuditOutcome outcome,
            Map<String, ?> metadata) {
        insert(action, target, targetId, outcome, metadata);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInCurrentTransaction(AuditAction action, AuditTarget target, Object targetId,
            AuditOutcome outcome, Map<String, ?> metadata) {
        insert(action, target, targetId, outcome, metadata);
    }

    private void insert(AuditAction action, AuditTarget target, Object targetId, AuditOutcome outcome,
            Map<String, ?> metadata) {
        jdbc.sql("""
                insert into audit_event
                    (id, occurred_at, actor, action, target_type, target_id, outcome, correlation_id, metadata)
                values
                    (:id, :occurredAt, :actor, :action, :targetType, :targetId, :outcome, :correlationId,
                     cast(:metadata as jsonb))""")
                .param("id", UUID.randomUUID())
                .param("occurredAt", OffsetDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS),
                        ZoneOffset.UTC))
                .param("actor", currentActor())
                .param("action", action.name())
                .param("targetType", target.name())
                .param("targetId", String.valueOf(targetId))
                .param("outcome", outcome.name())
                .param("correlationId", TraceIds.current(tracer))
                .param("metadata", json.writeValueAsString(metadata))
                .update();
    }

    /** The identity provider's subject; "system" for work without a signed-in user (tests, jobs). */
    static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            return token.getToken().getSubject();
        }
        return SYSTEM_ACTOR;
    }
}
