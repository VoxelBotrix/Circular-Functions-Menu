package dev.voxelbotrix.cfm.menu;

import dev.voxelbotrix.cfm.action.ActionExecutable;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.action.MenuAction;
import dev.voxelbotrix.cfm.api.ActionAvailability;

import java.util.Objects;

public record MenuEntry(
    String label,
    String actionType,
    MenuAction action,
    String iconId,
    String iconData,
    ActionAvailability availability,
    boolean sensitive,
    String targetCategory
) implements ActionExecutable {
    public MenuEntry {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(actionType, "actionType");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(availability, "availability");
        if (label.isBlank() || actionType.isBlank()) {
            throw new IllegalArgumentException("Menu entry label and action type must not be blank");
        }
        iconId = iconId == null ? "" : iconId.trim();
        iconData = iconData == null ? "" : iconData.trim();
        targetCategory = targetCategory == null ? "" : targetCategory.trim();
    }

    public MenuEntry(
        String label,
        String actionType,
        MenuAction action,
        String iconId,
        ActionAvailability availability,
        boolean sensitive,
        String targetCategory
    ) {
        this(label, actionType, action, iconId, "", availability, sensitive, targetCategory);
    }

    public MenuEntry(String label, String actionType, MenuAction action) {
        this(label, actionType, action, "", "", ActionAvailability.availableNow(), false, "");
    }

    @Override
    public ActionAvailability availability() {
        if (!availability.available()) {
            return availability;
        }
        ActionAvailability live = action.checkLiveAvailability();
        return live == null ? availability : live;
    }

    public boolean isCategory() {
        return BuiltinActionIds.CATEGORY.equals(actionType) && !targetCategory.isBlank();
    }

    public boolean isAvailable() {
        return availability().available();
    }
}
