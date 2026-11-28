package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.config.CategoryCatalog;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

final class CategoryCreateScreen extends Screen {
    private static final int MAX_CATEGORY_LENGTH = 64;
    private static final int ICON_BUTTON_SIZE = 20;

    private final Screen parent;
    private final Predicate<String> categoryExistsIgnoreCase;
    private final BiConsumer<String, String> onCreate;

    private String draftName = "";
    private String draftIcon = "";
    private String validationError = "";

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int iconBtnX;
    private int iconBtnY;

    CategoryCreateScreen(
        Screen parent,
        Predicate<String> categoryExistsIgnoreCase,
        BiConsumer<String, String> onCreate
    ) {
        super(Component.translatable("cfm.editor.create_category_title"));
        this.parent = parent;
        this.categoryExistsIgnoreCase = Objects.requireNonNull(categoryExistsIgnoreCase, "categoryExistsIgnoreCase");
        this.onCreate = Objects.requireNonNull(onCreate, "onCreate");
    }

    @Override
    protected void init() {
        clearWidgets();
        modalW = Math.min(340, width - 24);
        modalH = 148;
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 16;
        int innerW = modalW - 32;
        int fieldY = modalY + 54;
        int nameBoxW = Math.max(80, innerW - ICON_BUTTON_SIZE - 6);

        EditBox nameBox = new EditBox(font, innerX, fieldY, nameBoxW, 20, Component.translatable("cfm.editor.category_name_label"));
        nameBox.setMaxLength(MAX_CATEGORY_LENGTH);
        nameBox.setValue(draftName);
        nameBox.setResponder(value -> {
            draftName = value;
            validationError = "";
        });
        addRenderableWidget(nameBox);
        setInitialFocus(nameBox);

        iconBtnX = innerX + innerW - ICON_BUTTON_SIZE;
        iconBtnY = fieldY;

        int footerY = modalY + modalH - 28;
        int halfW = (innerW - 8) / 2;
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.create_btn"), button -> createAndClose())
            .bounds(innerX, footerY, halfW, 20)
            .build());
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds(innerX + halfW + 8, footerY, innerW - halfW - 8, 20)
            .build());
    }

    private void createAndClose() {
        String trimmed = draftName == null ? "" : draftName.trim();
        if (trimmed.isBlank()) {
            validationError = Component.translatable("cfm.editor.err_category_blank").getString();
            return;
        }
        if (CategoryCatalog.ROOT_CATEGORY.equalsIgnoreCase(trimmed)) {
            validationError = Component.translatable("cfm.editor.err_category_reserved").getString();
            return;
        }
        if (categoryExistsIgnoreCase.test(trimmed)) {
            validationError = Component.translatable("cfm.editor.err_category_duplicate", trimmed).getString();
            return;
        }
        String trimmedIcon = draftIcon == null ? "" : draftIcon.trim();
        onCreate.accept(trimmed, trimmedIcon);
        onClose();
    }

    private boolean isPointInIconButton(double mouseX, double mouseY) {
        return mouseX >= iconBtnX
            && mouseX < iconBtnX + ICON_BUTTON_SIZE
            && mouseY >= iconBtnY
            && mouseY < iconBtnY + ICON_BUTTON_SIZE;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            createAndClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (isPointInIconButton(event.x(), event.y())) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (minecraft != null) {
                    minecraft.setScreen(PickerScreen.forItems(this, chosen -> draftIcon = chosen));
                }
                return true;
            }
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                draftIcon = "";
                return true;
            }
        }
        return super.mouseClicked(event, isDoubleClick);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 30, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 30, modalX + modalW - 1, modalY + 31, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 30, CfmTheme.ACCENT_AMBER);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + modalH - 35, modalX + modalW - 1, modalY + modalH - 34, CfmTheme.BORDER_SUBTLE);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int innerX = modalX + 16;
        int innerW = modalW - 32;

        int badgeW = CfmTheme.drawBadge(guiGraphics, font, "CAT", modalX + 12, modalY + 9, 0xCC1E170A, CfmTheme.withAlpha(CfmTheme.ACCENT_AMBER, 0.7f), CfmTheme.ACCENT_AMBER);
        guiGraphics.drawString(font, title, modalX + 18 + badgeW, modalY + 11, CfmTheme.TEXT_PRIMARY, true);
        guiGraphics.drawString(font, Component.translatable("cfm.editor.category_name_label"), innerX, modalY + 42, CfmTheme.TEXT_SECONDARY, false);

        boolean iconHovered = isPointInIconButton(mouseX, mouseY);
        int iconFill = iconHovered ? CfmTheme.SURFACE_HOVER : CfmTheme.ICON_WELL_BG;
        int iconBorder = iconHovered ? CfmTheme.BORDER_FOCUSED : CfmTheme.BORDER_STRONG;
        CfmTheme.drawPanel(guiGraphics, iconBtnX, iconBtnY, ICON_BUTTON_SIZE, ICON_BUTTON_SIZE, iconFill, iconBorder);
        Item previewItem = BuiltinActionProviders.resolveItem(draftIcon);
        if (previewItem != Items.AIR) {
            guiGraphics.renderFakeItem(new ItemStack(previewItem), iconBtnX + 2, iconBtnY + 2);
        } else {
            int qx = iconBtnX + (ICON_BUTTON_SIZE - font.width("?")) / 2;
            int qy = iconBtnY + (ICON_BUTTON_SIZE - font.lineHeight) / 2;
            guiGraphics.drawString(font, "?", qx, qy, iconHovered ? CfmTheme.ACCENT_CYAN : CfmTheme.TEXT_MUTED, false);
        }

        if (!validationError.isBlank()) {
            String clipped = font.plainSubstrByWidth(validationError, innerW);
            guiGraphics.drawCenteredString(font, Component.literal(clipped), width / 2, modalY + 86, CfmTheme.TEXT_ERROR);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
