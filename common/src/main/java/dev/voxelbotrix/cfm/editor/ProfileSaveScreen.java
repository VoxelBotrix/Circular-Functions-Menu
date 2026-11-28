package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Objects;
import java.util.function.Consumer;

final class ProfileSaveScreen extends Screen {
    private static final int MAX_PROFILE_NAME_LENGTH = 48;

    private final Screen parent;
    private final Consumer<String> onSaveName;

    private String draftName = "";
    private String validationError = "";

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;

    ProfileSaveScreen(Screen parent, Consumer<String> onSaveName) {
        super(Component.translatable("cfm.editor.save_profile_title"));
        this.parent = parent;
        this.onSaveName = Objects.requireNonNull(onSaveName, "onSaveName");
    }

    @Override
    protected void init() {
        clearWidgets();
        modalW = Math.min(340, width - 24);
        modalH = 140;
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 16;
        int innerW = modalW - 32;
        int fieldY = modalY + 52;

        EditBox nameBox = new EditBox(font, innerX, fieldY, innerW, 20, Component.translatable("cfm.editor.profile_name_label"));
        nameBox.setMaxLength(MAX_PROFILE_NAME_LENGTH);
        nameBox.setValue(draftName);
        nameBox.setResponder(value -> {
            draftName = value;
            validationError = "";
        });
        addRenderableWidget(nameBox);
        setInitialFocus(nameBox);

        int footerY = modalY + modalH - 28;
        int halfW = (innerW - 8) / 2;
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds(innerX, footerY, halfW, 20)
            .build());
        addRenderableWidget(Button.builder(Component.translatable("cfm.settings.save_btn"), button -> saveAndClose())
            .bounds(innerX + halfW + 8, footerY, innerW - halfW - 8, 20)
            .build());
    }

    private void saveAndClose() {
        String trimmed = draftName == null ? "" : draftName.trim();
        if (trimmed.isBlank()) {
            validationError = Component.translatable("cfm.editor.err_profile_blank").getString();
            return;
        }
        onSaveName.accept(trimmed);
        onClose();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            saveAndClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 30, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 30, modalX + modalW - 1, modalY + 31, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 30, CfmTheme.ACCENT_CYAN);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + modalH - 35, modalX + modalW - 1, modalY + modalH - 34, CfmTheme.BORDER_SUBTLE);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int innerX = modalX + 16;
        int innerW = modalW - 32;

        int badgeW = CfmTheme.drawBadge(guiGraphics, font, "PRO", modalX + 12, modalY + 9, 0xCC0D1824, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
        guiGraphics.drawString(font, title, modalX + 18 + badgeW, modalY + 11, CfmTheme.TEXT_PRIMARY, true);

        guiGraphics.drawString(font, Component.translatable("cfm.editor.profile_name_label"), innerX, modalY + 41, CfmTheme.TEXT_SECONDARY, false);

        if (!validationError.isBlank()) {
            String clipped = font.plainSubstrByWidth(validationError, innerW);
            guiGraphics.drawCenteredString(font, Component.literal(clipped), width / 2, modalY + modalH - 48, CfmTheme.TEXT_ERROR);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
