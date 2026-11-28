package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.api.ActionPayload;

import java.util.Objects;

public record MenuItemRecord(
    String label,
    String icon,
    String actionType,
    ActionPayload payload
) {
    public MenuItemRecord {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(actionType, "actionType");
        Objects.requireNonNull(payload, "payload");
        label = label.trim();
        icon = icon == null ? "" : icon.trim();
        actionType = actionType.trim();
        if (label.isBlank()) {
            throw new IllegalArgumentException("Menu item label must not be blank");
        }
        if (actionType.isBlank()) {
            throw new IllegalArgumentException("Menu item actionType must not be blank");
        }
    }
}
