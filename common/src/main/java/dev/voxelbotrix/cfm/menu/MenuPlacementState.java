package dev.voxelbotrix.cfm.menu;

public final class MenuPlacementState {
    private boolean placementKeyDown;

    public boolean pressPlacementKey() {
        if (placementKeyDown) {
            return false;
        }
        placementKeyDown = true;
        return true;
    }

    public void releasePlacementKey() {
        placementKeyDown = false;
    }
}
