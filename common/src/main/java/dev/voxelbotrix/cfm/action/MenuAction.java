package dev.voxelbotrix.cfm.action;

import dev.voxelbotrix.cfm.api.ActionAvailability;

@FunctionalInterface
public interface MenuAction {
    ActionOutcome execute(String traceId);

    default ActionAvailability checkLiveAvailability() {
        return ActionAvailability.availableNow();
    }
}
