package dev.voxelbotrix.cfm.fabric;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.action.builtin.UseInventoryItemHandler;
import dev.voxelbotrix.cfm.action.builtin.UseInventoryItemPayload;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class CfmFabricMod implements ModInitializer {
    public static final String MOD_ID = BuiltinActionIds.MOD_ID;

    @Override
    public void onInitialize() {
        String traceId = TraceIds.newTraceId();
        PayloadTypeRegistry.playC2S().register(UseInventoryItemPayload.TYPE, UseInventoryItemPayload.STREAM_CODEC);
        ServerPlayNetworking.registerGlobalReceiver(
            UseInventoryItemPayload.TYPE,
            (payload, context) -> UseInventoryItemHandler.handleForPlayer(
                context == null ? null : context.player(),
                payload
            )
        );
        CfmLog.LOGGER.info(
            "event=mod.initialize trace_id={} module=fabric class=CfmFabricMod method=onInitialize status=success",
            traceId
        );
    }
}
