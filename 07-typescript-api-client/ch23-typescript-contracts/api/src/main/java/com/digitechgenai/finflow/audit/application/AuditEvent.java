package com.digitechgenai.finflow.audit.application;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditEvent(UUID id, Instant occurredAt, String actor, String action, String targetType,
        String targetId, String outcome, String correlationId, Map<String, Object> metadata) {
}
