package com.digitechgenai.finflow.shared.web;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;

/** The current trace ID, which FinFlow uses as its correlation ID (Chapter 14, Decision 3). */
public final class TraceIds {

    private TraceIds() {
    }

    // ObjectProvider: a @WebMvcTest slice has no tracing, and callers must still work there.
    public static @Nullable String current(ObjectProvider<Tracer> tracer) {
        Span span = tracer.getIfAvailable(() -> Tracer.NOOP).currentSpan();
        if (span == null || span.context().traceId().isEmpty()) {
            return null;
        }
        return span.context().traceId();
    }
}
