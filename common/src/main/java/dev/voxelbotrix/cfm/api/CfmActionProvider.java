package dev.voxelbotrix.cfm.api;

public interface CfmActionProvider {
    String actionTypeId();

    String displayName();

    default boolean isSensitive() {
        return false;
    }

    default ActionAvailability checkAvailability(ActionPayload payload) {
        return ActionAvailability.availableNow();
    }

    CfmActionResult execute(ActionPayload payload, ActionExecutionContext context);
}
