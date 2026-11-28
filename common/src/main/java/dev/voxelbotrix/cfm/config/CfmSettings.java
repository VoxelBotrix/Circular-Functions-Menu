package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.menu.MenuActivationState;
import dev.voxelbotrix.cfm.menu.MenuLayout;

import java.util.Objects;

public record CfmSettings(
    MenuLayout.Side side,
    boolean showActionFeedback,
    MenuActivationState.Mode activationMode,
    boolean hideModHuds,
    String activeProfile
) {
    public static final CfmSettings DEFAULT = new CfmSettings(
        MenuLayout.Side.LEFT,
        true,
        MenuActivationState.Mode.TOGGLE,
        true,
        ProfileStore.DEFAULT_PROFILE_NAME
    );

    public CfmSettings {
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(activationMode, "activationMode");
        activeProfile = normalizeProfileName(activeProfile);
    }

    public CfmSettings(MenuLayout.Side side, boolean showActionFeedback) {
        this(side, showActionFeedback, MenuActivationState.Mode.TOGGLE, true, ProfileStore.DEFAULT_PROFILE_NAME);
    }

    public CfmSettings(
        MenuLayout.Side side,
        boolean showActionFeedback,
        MenuActivationState.Mode activationMode,
        boolean hideModHuds
    ) {
        this(side, showActionFeedback, activationMode, hideModHuds, ProfileStore.DEFAULT_PROFILE_NAME);
    }

    public CfmSettings withSide(MenuLayout.Side nextSide) {
        return new CfmSettings(nextSide, showActionFeedback, activationMode, hideModHuds, activeProfile);
    }

    public CfmSettings withShowActionFeedback(boolean nextShowActionFeedback) {
        return new CfmSettings(side, nextShowActionFeedback, activationMode, hideModHuds, activeProfile);
    }

    public CfmSettings withActivationMode(MenuActivationState.Mode nextActivationMode) {
        return new CfmSettings(side, showActionFeedback, nextActivationMode, hideModHuds, activeProfile);
    }

    public CfmSettings withHideModHuds(boolean nextHideModHuds) {
        return new CfmSettings(side, showActionFeedback, activationMode, nextHideModHuds, activeProfile);
    }

    public CfmSettings withActiveProfile(String nextActiveProfile) {
        return new CfmSettings(side, showActionFeedback, activationMode, hideModHuds, nextActiveProfile);
    }

    private static String normalizeProfileName(String raw) {
        if (raw == null || raw.isBlank() || ProfileStore.DEFAULT_PROFILE_NAME.equalsIgnoreCase(raw.trim())) {
            return ProfileStore.DEFAULT_PROFILE_NAME;
        }
        return raw.trim();
    }
}
