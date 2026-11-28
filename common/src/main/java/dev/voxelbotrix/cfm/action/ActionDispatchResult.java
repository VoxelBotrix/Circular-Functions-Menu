package dev.voxelbotrix.cfm.action;

import java.util.Objects;

public record ActionDispatchResult(ActionOutcome outcome, String errorCode, String traceId) {
    public ActionDispatchResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(errorCode, "errorCode");
        Objects.requireNonNull(traceId, "traceId");
    }
}
