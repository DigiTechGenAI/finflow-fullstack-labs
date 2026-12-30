package com.digitechgenai.finflow.audit.application;

import java.time.Instant;

/** Optional filters; null means "any". */
public record AuditSearch(String actor, String targetId, Instant from, Instant to) {
}
