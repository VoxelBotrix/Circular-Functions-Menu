package dev.voxelbotrix.cfm.fabric;

import dev.voxelbotrix.cfm.client.CfmClient;
import dev.voxelbotrix.cfm.editor.CfmSettingsScreenFactory;
import dev.voxelbotrix.cfm.fabric.compat.YaclCfmSettingsScreen;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import dev.voxelbotrix.cfm.platform.CfmPlatform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class CfmFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        String traceId = TraceIds.newTraceId();
        CfmClient.initialize(CfmPlatform.services().configDir());
        if (CfmPlatform.services().isModLoaded(YaclCfmSettingsScreen.MOD_ID)) {
            CfmSettingsScreenFactory.registerExternalFactory(YaclCfmSettingsScreen::create);
            CfmLog.LOGGER.debug(
                "event=compat.yacl.registered trace_id={} module=fabric class=CfmFabricClient method=onInitializeClient status=success",
                traceId
            );
        }
        for (KeyMapping mapping : CfmClient.keyMappings()) {
            KeyBindingHelper.registerKeyBinding(mapping);
        }
        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath(CfmFabricMod.MOD_ID, "menu_overlay"),
            (guiGraphics, deltaTracker) -> CfmClient.renderMenuOverlay(guiGraphics, Minecraft.getInstance())
        );
        ClientTickEvents.END_CLIENT_TICK.register(CfmClient::onEndClientTick);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> CfmClient.onConnectionStateChanged(client)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> CfmClient.onConnectionStateChanged(null)));
        CfmLog.LOGGER.info(
            "event=client.initialize trace_id={} module=fabric class=CfmFabricClient method=onInitializeClient status=success",
            traceId
        );
    }
}
