package dev.voxelbotrix.cfm.logging;

import java.util.UUID;

public final class TraceIds {
    private TraceIds() {
    }

    public static String newTraceId() {
        return "cfm-" + UUID.randomUUID().toString().substring(0, 12);
    }
}
