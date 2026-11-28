package dev.voxelbotrix.cfm.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuActivationStateTest {
    @Test
    void holdReleaseClosesOnlyTheHoldOpenedMenu() {
        MenuActivationState activation = new MenuActivationState();

        assertTrue(activation.updateHold(true));
        assertTrue(activation.isOpen());
        assertTrue(activation.updateHold(false));
        assertFalse(activation.isOpen());
    }

    @Test
    void holdReleaseDoesNotCloseToggleMode() {
        MenuActivationState activation = new MenuActivationState();

        assertTrue(activation.toggle());
        assertFalse(activation.updateHold(false));
        assertTrue(activation.isOpen());
        assertTrue(activation.toggle());
        assertFalse(activation.isOpen());
    }

    @Test
    void closingHoldExternallySuppressesReopenUntilPhysicalKeyReleases() {
        MenuActivationState activation = new MenuActivationState();

        assertTrue(activation.updateHold(true));
        assertTrue(activation.isOpen());

        assertTrue(activation.close());
        assertFalse(activation.isOpen());

        assertFalse(activation.updateHold(true));
        assertFalse(activation.isOpen());

        assertFalse(activation.updateHold(false));
        assertTrue(activation.updateHold(true));
        assertTrue(activation.isOpen());
    }

    @Test
    void syncHoldReleasedClearsSuppressionWhileScreenWasOpen() {
        MenuActivationState activation = new MenuActivationState();

        assertTrue(activation.updateHold(true));
        assertTrue(activation.close());

        activation.syncHoldReleased(true);
        assertFalse(activation.updateHold(true));

        activation.syncHoldReleased(false);
        assertTrue(activation.updateHold(true));
        assertTrue(activation.isOpen());
    }
}
