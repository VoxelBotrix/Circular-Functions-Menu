package dev.voxelbotrix.cfm.menu;

public final class MenuActivationState {
    private boolean open;
    private Mode mode;
    private boolean holdSuppressedUntilRelease;

    public boolean isOpen() {
        return open;
    }

    public Mode mode() {
        return mode;
    }

    public boolean toggle() {
        holdSuppressedUntilRelease = false;
        if (open) {
            return closeInternal(false);
        }
        open = true;
        mode = Mode.TOGGLE;
        return true;
    }

    public boolean updateHold(boolean pressed) {
        if (!pressed) {
            holdSuppressedUntilRelease = false;
            if (open && mode == Mode.HOLD) {
                return closeInternal(false);
            }
            return false;
        }
        if (holdSuppressedUntilRelease) {
            return false;
        }
        if (!open) {
            open = true;
            mode = Mode.HOLD;
            return true;
        }
        return false;
    }

    public void syncHoldReleased(boolean pressed) {
        if (!pressed) {
            holdSuppressedUntilRelease = false;
        }
    }

    public boolean close() {
        return closeInternal(mode == Mode.HOLD);
    }

    public void reset() {
        open = false;
        mode = null;
        holdSuppressedUntilRelease = false;
    }

    private boolean closeInternal(boolean suppressHoldUntilRelease) {
        if (suppressHoldUntilRelease) {
            holdSuppressedUntilRelease = true;
        }
        if (!open) {
            return false;
        }
        open = false;
        mode = null;
        return true;
    }

    public enum Mode {
        TOGGLE,
        HOLD
    }
}
