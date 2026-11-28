package dev.voxelbotrix.cfm.api;

import java.util.Objects;

public record ActionExecutionContext(String traceId) {
    public ActionExecutionContext {
        Objects.requireNonNull(traceId, "traceId");
        if (traceId.isBlank()) {
            throw new IllegalArgumentException("traceId must not be blank");
        }
    }
}
