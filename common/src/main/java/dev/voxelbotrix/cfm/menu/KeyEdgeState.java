package dev.voxelbotrix.cfm.menu;

public final class KeyEdgeState {
    private boolean wasDown;

    public boolean update(boolean isDown) {
        boolean risingEdge = isDown && !wasDown;
        wasDown = isDown;
        return risingEdge;
    }

    public boolean isDown() {
        return wasDown;
    }

    public void reset() {
        wasDown = false;
    }
}
