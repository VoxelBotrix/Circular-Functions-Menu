package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

public final class PickerScreen extends Screen {
    private static final int ROW_HEIGHT = 24;
    private static final int MAX_SEARCH_LENGTH = 128;

    private final Screen parent;
    private final List<Option> allOptions;
    private final Consumer<String> onSelected;

    private EditBox searchBox;
    private String searchQuery = "";
    private List<Option> filteredOptions = List.of();
    private int scrollOffset;

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int listTop;
    private int listBottom;

    private PickerScreen(Component title, Screen parent, List<Option> options, Consumer<String> onSelected) {
        super(title);
        this.parent = parent;
        this.allOptions = List.copyOf(options);
        this.onSelected = Objects.requireNonNull(onSelected, "onSelected");
        this.filteredOptions = this.allOptions;
    }

    public static PickerScreen forItems(Screen parent, Consumer<String> onSelected) {
        List<Option> options = new ArrayList<>();
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            Item item = BuiltinActionProviders.resolveItem(id.toString());
            if (item == Items.AIR) {
                continue;
            }
            String display = new ItemStack(item).getHoverName().getString();
            options.add(new Option(id.toString(), display, id.toString(), id.toString()));
        }
        options.sort(Comparator.comparing(Option::value));
        return new PickerScreen(Component.translatable("cfm.editor.pick_item_title"), parent, options, onSelected);
    }

    public static PickerScreen forKeybinds(Screen parent, Consumer<String> onSelected) {
        List<Option> options = new ArrayList<>();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options != null && minecraft.options.keyMappings != null) {
            for (KeyMapping mapping : minecraft.options.keyMappings) {
                if (mapping == null) {
                    continue;
                }
                String translated = Component.translatable(mapping.getName()).getString();
                String bound = mapping.getTranslatedKeyMessage().getString();
                options.add(new Option(mapping.getName(), translated, "[" + bound + "]  " + mapping.getName(), ""));
            }
        }
        options.sort(Comparator.comparing(Option::label, String.CASE_INSENSITIVE_ORDER));
        return new PickerScreen(Component.translatable("cfm.editor.pick_key_title"), parent, options, onSelected);
    }

    @Override
    protected void init() {
        clearWidgets();
        modalW = Math.min(460, width - 24);
        modalH = Math.min(340, height - 24);
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 12;
        int innerW = modalW - 24;

        searchBox = new EditBox(font, innerX, modalY + 36, innerW, 20, Component.translatable("cfm.editor.search"));
        searchBox.setMaxLength(MAX_SEARCH_LENGTH);
        searchBox.setValue(searchQuery);
        searchBox.setHint(Component.translatable("cfm.editor.search"));
        searchBox.setResponder(this::applyFilter);
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);

        listTop = modalY + 64;
        listBottom = Math.max(listTop + ROW_HEIGHT, modalY + modalH - 40);

        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds((width - 100) / 2, modalY + modalH - 28, 100, 20)
            .build());

        applyFilter(searchQuery);
    }

    private void applyFilter(String query) {
        String next = query == null ? "" : query;
        boolean queryChanged = !next.equals(searchQuery);
        searchQuery = next;
        String normalized = next.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            filteredOptions = allOptions;
        } else {
            List<Option> matches = new ArrayList<>();
            for (Option option : allOptions) {
                if (option.label().toLowerCase(Locale.ROOT).contains(normalized)
                    || option.subLabel().toLowerCase(Locale.ROOT).contains(normalized)
                    || option.value().toLowerCase(Locale.ROOT).contains(normalized)) {
                    matches.add(option);
                }
            }
            filteredOptions = matches;
        }
        if (queryChanged) {
            scrollOffset = 0;
        }
    }

    private int visibleRows() {
        return Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 28, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 28, modalX + modalW - 1, modalY + 29, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 28, CfmTheme.ACCENT_CYAN);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + modalH - 35, modalX + modalW - 1, modalY + modalH - 34, CfmTheme.BORDER_SUBTLE);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.drawString(font, title, modalX + 14, modalY + 10, CfmTheme.TEXT_PRIMARY, true);

        String countBadge = filteredOptions.size() + " / " + allOptions.size();
        int countW = font.width(countBadge) + 8;
        CfmTheme.drawBadge(guiGraphics, font, countBadge, modalX + modalW - countW - 12, modalY + 8, 0xCC112030, CfmTheme.BORDER_STRONG, CfmTheme.TEXT_SECONDARY);

        int innerX = modalX + 12;
        int innerW = modalW - 24;
        CfmTheme.drawPanel(guiGraphics, innerX, listTop, innerW, listBottom - listTop, CfmTheme.PANEL_INNER_BG, CfmTheme.BORDER_SUBTLE);

        int rows = visibleRows();
        int maxOffset = Math.max(0, filteredOptions.size() - rows);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxOffset));

        for (int row = 0; row < rows; row++) {
            int index = scrollOffset + row;
            if (index >= filteredOptions.size()) {
                break;
            }
            Option option = filteredOptions.get(index);
            int rowY = listTop + row * ROW_HEIGHT;
            boolean hovered = mouseX >= innerX + 2 && mouseX < innerX + innerW - 8 && mouseY >= rowY + 1 && mouseY < rowY + ROW_HEIGHT - 1;
            int rowFill = hovered ? CfmTheme.SURFACE_HOVER : (row % 2 == 0 ? CfmTheme.SURFACE_BG : 0xB8121B28);
            CfmTheme.drawPanel(guiGraphics, innerX + 3, rowY + 1, innerW - 10, ROW_HEIGHT - 2, rowFill, hovered ? CfmTheme.BORDER_FOCUSED : CfmTheme.BORDER_SUBTLE);
            if (hovered) {
                guiGraphics.fill(RenderPipelines.GUI, innerX + 3, rowY + 2, innerX + 5, rowY + ROW_HEIGHT - 2, CfmTheme.ACCENT_CYAN);
            }

            int textX = innerX + 10;
            if (!option.iconId().isBlank()) {
                Item item = BuiltinActionProviders.resolveItem(option.iconId());
                if (item != Items.AIR) {
                    guiGraphics.renderFakeItem(new ItemStack(item), innerX + 7, rowY + 4);
                    textX = innerX + 28;
                }
            }
            int available = Math.max(30, innerW - (textX - innerX) - 16);
            String label = font.plainSubstrByWidth(option.label(), available);
            guiGraphics.drawString(font, label, textX, rowY + 8, CfmTheme.TEXT_PRIMARY, true);

            int remaining = available - font.width(label) - 10;
            if (remaining > 36 && !option.subLabel().isBlank()) {
                String sub = font.plainSubstrByWidth(option.subLabel(), remaining);
                int subX = innerX + innerW - 14 - font.width(sub);
                guiGraphics.drawString(font, sub, subX, rowY + 8, CfmTheme.TEXT_MUTED, false);
            }
        }

        CfmTheme.drawScrollbar(guiGraphics, innerX + innerW - 5, listTop + 3, listBottom - 3, filteredOptions.size(), rows, scrollOffset);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int maxOffset = Math.max(0, filteredOptions.size() - visibleRows());
        int delta = verticalAmount > 0 ? -3 : 3;
        scrollOffset = Math.max(0, Math.min(scrollOffset + delta, maxOffset));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (super.mouseClicked(event, isDoubleClick)) {
            return true;
        }
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        int innerX = modalX + 12;
        int innerW = modalW - 24;
        if (event.x() >= innerX && event.x() < innerX + innerW - 6 && event.y() >= listTop && event.y() < listBottom) {
            int row = (int) ((event.y() - listTop) / ROW_HEIGHT);
            int index = scrollOffset + row;
            if (index >= 0 && index < filteredOptions.size()) {
                String chosen = filteredOptions.get(index).value();
                onSelected.accept(chosen);
                onClose();
                return true;
            }
        }
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    public record Option(String value, String label, String subLabel, String iconId) {
    }
}
