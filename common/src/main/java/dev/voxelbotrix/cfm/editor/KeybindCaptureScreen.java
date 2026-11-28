package dev.voxelbotrix.cfm.editor;

import com.mojang.blaze3d.platform.InputConstants;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class KeybindCaptureScreen extends Screen {
    private final Component bindingLabel;
    private final KeyMapping targetMapping;
    private final Supplier<Screen> returnScreenFactory;
    private final Consumer<Screen> onReturned;

    private Button cancelButton;
    private Button unbindButton;
    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;

    public KeybindCaptureScreen(
        Component bindingLabel,
        KeyMapping targetMapping,
        Supplier<Screen> returnScreenFactory
    ) {
        this(bindingLabel, targetMapping, returnScreenFactory, null);
    }

    public KeybindCaptureScreen(
        Component bindingLabel,
        KeyMapping targetMapping,
        Supplier<Screen> returnScreenFactory,
        Consumer<Screen> onReturned
    ) {
        super(Component.translatable("cfm.settings.keybind.capture_title"));
        this.bindingLabel = Objects.requireNonNull(bindingLabel, "bindingLabel");
        this.targetMapping = Objects.requireNonNull(targetMapping, "targetMapping");
        this.returnScreenFactory = Objects.requireNonNull(returnScreenFactory, "returnScreenFactory");
        this.onReturned = onReturned;
    }

    @Override
    protected void init() {
        clearWidgets();
        modalW = Math.min(340, width - 24);
        modalH = 128;
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 16;
        int innerW = modalW - 32;
        int footerY = modalY + modalH - 30;
        int halfW = (innerW - 8) / 2;

        unbindButton = addRenderableWidget(Button.builder(
            Component.translatable("cfm.settings.keybind.unbind"),
            button -> applyBinding(InputConstants.UNKNOWN)
        ).bounds(innerX, footerY, halfW, 20).build());

        cancelButton = addRenderableWidget(Button.builder(
            Component.translatable("cfm.editor.cancel"),
            button -> onClose()
        ).bounds(innerX + halfW + 8, footerY, innerW - halfW - 8, 20).build());
    }

    private void applyBinding(InputConstants.Key key) {
        targetMapping.setKey(key);
        KeyMapping.resetMapping();
        if (minecraft != null && minecraft.options != null) {
            minecraft.options.save();
        }
        onClose();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            applyBinding(InputConstants.UNKNOWN);
            return true;
        }
        applyBinding(InputConstants.getKey(event));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if ((cancelButton != null && cancelButton.isMouseOver(event.x(), event.y()))
            || (unbindButton != null && unbindButton.isMouseOver(event.x(), event.y()))) {
            return super.mouseClicked(event, isDoubleClick);
        }
        applyBinding(InputConstants.Type.MOUSE.getOrCreate(event.button()));
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 28, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 28, modalX + modalW - 1, modalY + 29, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 28, CfmTheme.ACCENT_CYAN);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int badgeW = CfmTheme.drawBadge(guiGraphics, font, "KEY", modalX + 12, modalY + 8, 0xCC112A3A, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
        guiGraphics.drawString(font, bindingLabel, modalX + 18 + badgeW, modalY + 10, CfmTheme.TEXT_PRIMARY, true);

        guiGraphics.drawCenteredString(
            font,
            Component.translatable("cfm.settings.keybind.capture_prompt"),
            width / 2,
            modalY + 46,
            CfmTheme.ACCENT_CYAN
        );
        guiGraphics.drawCenteredString(
            font,
            Component.translatable("cfm.settings.keybind.current", targetMapping.getTranslatedKeyMessage()),
            width / 2,
            modalY + 66,
            CfmTheme.TEXT_SECONDARY
        );
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            Screen next = returnScreenFactory.get();
            minecraft.setScreen(next);
            if (onReturned != null && next != null) {
                onReturned.accept(next);
            }
        }
    }
}
