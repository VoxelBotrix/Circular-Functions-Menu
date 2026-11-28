package dev.voxelbotrix.cfm.mixin;

import dev.voxelbotrix.cfm.client.CfmClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Gui.class, priority = 100)
public abstract class GuiMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private void renderCameraOverlays(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderCrosshair(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderHotbarAndDecorations(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderEffects(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderBossOverlay(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderSleepOverlay(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderDemoOverlay(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderScoreboardSidebar(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderOverlayMessage(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderTitle(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderChat(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderTabList(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
    }

    @Shadow
    private void renderSubtitleOverlay(GuiGraphics guiGraphics, boolean defer) {
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void cfm$hideExternalModHudsWhileMenuOpen(
        GuiGraphics guiGraphics,
        DeltaTracker deltaTracker,
        CallbackInfo ci
    ) {
        if (minecraft == null
            || minecraft.level == null
            || minecraft.screen != null
            || minecraft.options == null
            || minecraft.options.hideGui
            || !CfmClient.shouldHideModHuds()) {
            return;
        }
        ci.cancel();
        CfmClient.setSuppressingModHudLayers(true);
        try {
            renderCameraOverlays(guiGraphics, deltaTracker);
            renderCrosshair(guiGraphics, deltaTracker);
            guiGraphics.nextStratum();
            renderHotbarAndDecorations(guiGraphics, deltaTracker);
            renderEffects(guiGraphics, deltaTracker);
            renderBossOverlay(guiGraphics, deltaTracker);
            renderSleepOverlay(guiGraphics, deltaTracker);
            renderDemoOverlay(guiGraphics, deltaTracker);
            renderScoreboardSidebar(guiGraphics, deltaTracker);
            renderOverlayMessage(guiGraphics, deltaTracker);
            renderTitle(guiGraphics, deltaTracker);
            renderChat(guiGraphics, deltaTracker);
            renderTabList(guiGraphics, deltaTracker);
            renderSubtitleOverlay(guiGraphics, true);
        } finally {
            CfmClient.setSuppressingModHudLayers(false);
        }
        guiGraphics.nextStratum();
        CfmClient.renderMenuOverlay(guiGraphics, minecraft);
    }
}
