package dev.voxelbotrix.cfm.fabric.mixin;

import dev.voxelbotrix.cfm.client.CfmClient;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.impl.client.rendering.hud.HudElementRegistryImpl;
import net.fabricmc.fabric.impl.client.rendering.hud.HudLayer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = HudElementRegistryImpl.RootLayer.class, remap = false)
public abstract class HudRootLayerMixin {
    @Shadow
    @Final
    private List<HudLayer> layers;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void cfm$skipExternalHudLayersWhileMenuOpen(
        GuiGraphics context,
        DeltaTracker tickCounter,
        HudElement vanillaElement,
        CallbackInfo ci
    ) {
        if (!CfmClient.isSuppressingModHudLayers()) {
            return;
        }
        ci.cancel();
        for (HudLayer layer : layers) {
            if (!layer.isRemoved() && CfmClient.isVanillaHudLayerNamespace(layer.id().getNamespace())) {
                layer.element(vanillaElement).render(context, tickCounter);
            }
        }
    }
}
