package dev.voxelbotrix.cfm.api;

import java.util.Objects;

public record ActionAvailability(boolean available, String reasonCode, String reasonMessage) {
    private static final ActionAvailability AVAILABLE = new ActionAvailability(true, "", "");

    public ActionAvailability {
        Objects.requireNonNull(reasonCode, "reasonCode");
        Objects.requireNonNull(reasonMessage, "reasonMessage");
    }

    public static ActionAvailability availableNow() {
        return AVAILABLE;
    }

    public static ActionAvailability unavailable(String reasonCode, String reasonMessage) {
        if (reasonCode == null || reasonCode.isBlank()) {
            throw new IllegalArgumentException("reasonCode must not be blank");
        }
        return new ActionAvailability(false, reasonCode, reasonMessage == null ? "" : reasonMessage);
    }
}
