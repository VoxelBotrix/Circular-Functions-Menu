package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Objects;

final class CategoryDeleteConfirmScreen extends Screen {
    private final Screen parent;
    private final String categoryName;
    private final int shortcutCount;
    private final Runnable onConfirm;

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;

    CategoryDeleteConfirmScreen(
        Screen parent,
        String categoryName,
        int shortcutCount,
        Runnable onConfirm
    ) {
        super(Component.translatable("cfm.editor.delete_category_title"));
        this.parent = parent;
        this.categoryName = Objects.requireNonNull(categoryName, "categoryName");
        this.shortcutCount = Math.max(0, shortcutCount);
        this.onConfirm = Objects.requireNonNull(onConfirm, "onConfirm");
    }

    @Override
    protected void init() {
        clearWidgets();
        modalW = Math.min(360, width - 24);
        modalH = 144;
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 16;
        int innerW = modalW - 32;
        int footerY = modalY + modalH - 28;
        int halfW = (innerW - 8) / 2;

        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.delete_btn"), button -> {
            onConfirm.run();
            if (minecraft != null && minecraft.screen == this) {
                onClose();
            }
        }).bounds(innerX, footerY, halfW, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds(innerX + halfW + 8, footerY, innerW - halfW - 8, 20)
            .build());
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_DISABLED);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 30, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 30, modalX + modalW - 1, modalY + 31, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 30, CfmTheme.ACCENT_RED);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + modalH - 35, modalX + modalW - 1, modalY + modalH - 34, CfmTheme.BORDER_SUBTLE);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int innerX = modalX + 16;
        int innerW = modalW - 32;

        int badgeW = CfmTheme.drawBadge(guiGraphics, font, "DEL", modalX + 12, modalY + 9, 0xCC281014, CfmTheme.withAlpha(CfmTheme.ACCENT_RED, 0.75f), CfmTheme.ACCENT_RED);
        guiGraphics.drawString(font, title, modalX + 18 + badgeW, modalY + 11, CfmTheme.TEXT_PRIMARY, true);

        Component prompt = Component.translatable("cfm.editor.delete_category_prompt", categoryName);
        Component detail = shortcutCount > 0
            ? Component.translatable("cfm.editor.delete_category_detail_count", shortcutCount)
            : Component.translatable("cfm.editor.delete_category_detail_empty");

        int y = modalY + 44;
        List<FormattedCharSequence> promptLines = font.split(prompt, innerW);
        for (FormattedCharSequence line : promptLines) {
            guiGraphics.drawString(font, line, innerX, y, CfmTheme.TEXT_PRIMARY, false);
            y += font.lineHeight + 3;
        }
        y += 4;
        List<FormattedCharSequence> detailLines = font.split(detail, innerW);
        for (FormattedCharSequence line : detailLines) {
            if (y + font.lineHeight > modalY + modalH - 40) {
                break;
            }
            guiGraphics.drawString(font, line, innerX, y, CfmTheme.TEXT_ERROR, false);
            y += font.lineHeight + 3;
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
