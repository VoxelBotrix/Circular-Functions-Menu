package dev.voxelbotrix.cfm.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuPlacementStateTest {
    @Test
    void placementChangesOncePerPressAndReleaseRearmsIt() {
        MenuPlacementState state = new MenuPlacementState();

        assertTrue(state.pressPlacementKey());
        assertFalse(state.pressPlacementKey());
        state.releasePlacementKey();
        assertTrue(state.pressPlacementKey());
    }
}
