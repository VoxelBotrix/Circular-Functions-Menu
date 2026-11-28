package dev.voxelbotrix.cfm.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyEdgeStateTest {
    @Test
    void risingEdgeFiresOncePerPhysicalPressAndRearmsOnRelease() {
        KeyEdgeState edge = new KeyEdgeState();

        assertFalse(edge.update(false));
        assertTrue(edge.update(true));
        assertFalse(edge.update(true));
        assertTrue(edge.isDown());
        assertFalse(edge.update(false));
        assertFalse(edge.isDown());
        assertTrue(edge.update(true));

        edge.reset();
        assertFalse(edge.isDown());
    }
}
