package com.digitechgenai.finflow.audit.application;

import java.util.List;

public record AuditPage(List<AuditEvent> items, String nextCursor) {
}
