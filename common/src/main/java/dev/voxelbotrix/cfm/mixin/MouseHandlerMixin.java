package dev.voxelbotrix.cfm.mixin;

import dev.voxelbotrix.cfm.client.CfmClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void cfm$onScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (minecraft != null
            && minecraft.getWindow() != null
            && window == minecraft.getWindow().handle()
            && CfmClient.handleHudMouseScroll(yOffset)) {
            ci.cancel();
        }
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void cfm$onButton(long window, MouseButtonInfo buttonInfo, int action, CallbackInfo ci) {
        if (minecraft != null
            && minecraft.getWindow() != null
            && window == minecraft.getWindow().handle()
            && CfmClient.handleHudMouseButton(buttonInfo, action)) {
            ci.cancel();
        }
    }
}
