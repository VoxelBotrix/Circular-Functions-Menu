package dev.voxelbotrix.cfm.platform;

import dev.voxelbotrix.cfm.action.builtin.UseInventoryItemPayload;

import java.nio.file.Path;

public interface PlatformServices {
    String loaderName();

    Path configDir();

    boolean isModLoaded(String modId);

    boolean canSendUseInventoryItem();

    void sendUseInventoryItem(UseInventoryItemPayload payload);
}
