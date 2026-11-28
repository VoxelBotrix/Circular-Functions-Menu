package dev.voxelbotrix.cfm.fabric.platform;

import dev.voxelbotrix.cfm.action.builtin.UseInventoryItemPayload;
import dev.voxelbotrix.cfm.platform.PlatformServices;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

public final class FabricPlatformServices implements PlatformServices {
    @Override
    public String loaderName() {
        return "fabric";
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public boolean canSendUseInventoryItem() {
        return ClientPlayNetworking.canSend(UseInventoryItemPayload.TYPE);
    }

    @Override
    public void sendUseInventoryItem(UseInventoryItemPayload payload) {
        ClientPlayNetworking.send(payload);
    }
}
