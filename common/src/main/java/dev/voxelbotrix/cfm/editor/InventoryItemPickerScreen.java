package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.action.builtin.ItemStackSnapshot;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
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

public final class InventoryItemPickerScreen extends Screen {
    private static final int ROW_HEIGHT = 24;
    private static final int MAX_SEARCH_LENGTH = 128;
    private static final int SLOT_SIZE = 22;
    private static final int SLOT_GAP = 3;
    private static final int GRID_COLS = 9;
    private static final int GRID_WIDTH = GRID_COLS * SLOT_SIZE + (GRID_COLS - 1) * SLOT_GAP;

    public enum Tab {
        INVENTORY,
        ALL_ITEMS
    }

    public record PickedItem(String itemId, String itemData, String displayName) {
        public PickedItem {
            itemId = itemId == null ? "" : itemId.trim();
            itemData = itemData == null ? "" : itemData.trim();
            displayName = displayName == null ? "" : displayName.trim();
        }
    }

    private record ItemOption(String id, String label) {
    }

    private record SlotCell(int x, int y, ItemStack stack, boolean highlightBorder, String emptyTag) {
    }

    private final Screen parent;
    private final Consumer<PickedItem> onSelected;
    private final List<ItemOption> allItems;

    private Tab activeTab;
    private EditBox searchBox;
    private String searchQuery = "";
    private List<ItemOption> filteredItems;
    private int scrollOffset;

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int tabBtnY;
    private int invTabX;
    private int invTabW;
    private int allTabX;
    private int allTabW;
    private int contentTop;
    private int contentBottom;
    private int listTop;
    private int listBottom;

    private InventoryItemPickerScreen(Screen parent, Tab initialTab, Consumer<PickedItem> onSelected) {
        super(Component.translatable("cfm.editor.pick_item_title"));
        this.parent = parent;
        this.onSelected = Objects.requireNonNull(onSelected, "onSelected");
        this.allItems = buildAllItemOptions();
        this.filteredItems = this.allItems;
        Minecraft client = Minecraft.getInstance();
        boolean hasPlayer = client != null && client.player != null;
        this.activeTab = (initialTab == Tab.INVENTORY && hasPlayer) ? Tab.INVENTORY : Tab.ALL_ITEMS;
    }

    public static InventoryItemPickerScreen forInventory(Screen parent, Consumer<PickedItem> onSelected) {
        return new InventoryItemPickerScreen(parent, Tab.INVENTORY, onSelected);
    }

    public static InventoryItemPickerScreen forAllItems(Screen parent, Consumer<PickedItem> onSelected) {
        return new InventoryItemPickerScreen(parent, Tab.ALL_ITEMS, onSelected);
    }

    private static List<ItemOption> buildAllItemOptions() {
        List<ItemOption> options = new ArrayList<>();
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            Item item = BuiltinActionProviders.resolveItem(id.toString());
            if (item == Items.AIR) {
                continue;
            }
            String display = new ItemStack(item).getHoverName().getString();
            options.add(new ItemOption(id.toString(), display));
        }
        options.sort(Comparator.comparing(ItemOption::id));
        return List.copyOf(options);
    }

    @Override
    protected void init() {
        clearWidgets();
        boolean hasPlayer = minecraft != null && minecraft.player != null;
        if (!hasPlayer && activeTab == Tab.INVENTORY) {
            activeTab = Tab.ALL_ITEMS;
        }

        modalW = Math.min(460, width - 24);
        modalH = Math.min(340, height - 24);
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 12;
        int innerW = modalW - 24;
        int tabGap = 6;
        tabBtnY = modalY + 34;
        invTabW = (innerW - tabGap) / 2;
        allTabW = innerW - invTabW - tabGap;
        invTabX = innerX;
        allTabX = innerX + invTabW + tabGap;

        Button invTabBtn = Button.builder(
            Component.translatable("cfm.editor.picker_tab_inventory"),
            button -> {
                if (activeTab != Tab.INVENTORY) {
                    activeTab = Tab.INVENTORY;
                    init();
                }
            }
        ).bounds(invTabX, tabBtnY, invTabW, 20).build();
        invTabBtn.active = hasPlayer;
        addRenderableWidget(invTabBtn);

        addRenderableWidget(Button.builder(
            Component.translatable("cfm.editor.picker_tab_all_items"),
            button -> {
                if (activeTab != Tab.ALL_ITEMS) {
                    activeTab = Tab.ALL_ITEMS;
                    init();
                }
            }
        ).bounds(allTabX, tabBtnY, allTabW, 20).build());

        contentTop = modalY + 62;
        contentBottom = Math.max(contentTop + ROW_HEIGHT, modalY + modalH - 40);

        searchBox = null;
        if (activeTab == Tab.ALL_ITEMS) {
            searchBox = new EditBox(font, innerX, contentTop, innerW, 20, Component.translatable("cfm.editor.search"));
            searchBox.setMaxLength(MAX_SEARCH_LENGTH);
            searchBox.setValue(searchQuery);
            searchBox.setHint(Component.translatable("cfm.editor.search"));
            searchBox.setResponder(this::applyFilter);
            addRenderableWidget(searchBox);
            setInitialFocus(searchBox);
            listTop = contentTop + 26;
            listBottom = Math.max(listTop + ROW_HEIGHT, contentBottom);
            applyFilter(searchQuery);
        }

        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds((width - 100) / 2, modalY + modalH - 28, 100, 20)
            .build());
    }

    private void applyFilter(String query) {
        String next = query == null ? "" : query;
        boolean queryChanged = !next.equals(searchQuery);
        searchQuery = next;
        String normalized = next.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            filteredItems = allItems;
        } else {
            List<ItemOption> matches = new ArrayList<>();
            for (ItemOption option : allItems) {
                if (option.label().toLowerCase(Locale.ROOT).contains(normalized)
                    || option.id().toLowerCase(Locale.ROOT).contains(normalized)) {
                    matches.add(option);
                }
            }
            filteredItems = matches;
        }
        if (queryChanged) {
            scrollOffset = 0;
        }
    }

    private int visibleRows() {
        return Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
    }

    private List<SlotCell> buildInventoryCells() {
        List<SlotCell> cells = new ArrayList<>(41);
        if (minecraft == null || minecraft.player == null) {
            return cells;
        }
        LocalPlayer player = minecraft.player;
        Inventory inventory = player.getInventory();
        int gridX = modalX + (modalW - GRID_WIDTH) / 2;
        int availableH = contentBottom - contentTop;
        int sectionGap = availableH >= 190 ? 11 : 6;
        int labelGap = 11;

        int equipLabelY = contentTop + (availableH >= 190 ? 10 : 5);
        int equipRowY = equipLabelY + labelGap;
        cells.add(new SlotCell(gridX, equipRowY, player.getItemBySlot(EquipmentSlot.HEAD), false, "H"));
        cells.add(new SlotCell(gridX + (SLOT_SIZE + SLOT_GAP), equipRowY, player.getItemBySlot(EquipmentSlot.CHEST), false, "C"));
        cells.add(new SlotCell(gridX + 2 * (SLOT_SIZE + SLOT_GAP), equipRowY, player.getItemBySlot(EquipmentSlot.LEGS), false, "L"));
        cells.add(new SlotCell(gridX + 3 * (SLOT_SIZE + SLOT_GAP), equipRowY, player.getItemBySlot(EquipmentSlot.FEET), false, "B"));
        int offhandX = gridX + 8 * (SLOT_SIZE + SLOT_GAP);
        cells.add(new SlotCell(offhandX, equipRowY, player.getItemBySlot(EquipmentSlot.OFFHAND), true, "OFF"));

        int mainLabelY = equipRowY + SLOT_SIZE + sectionGap;
        int mainStartY = mainLabelY + labelGap;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                int slot = 9 + row * GRID_COLS + col;
                int x = gridX + col * (SLOT_SIZE + SLOT_GAP);
                int y = mainStartY + row * (SLOT_SIZE + SLOT_GAP);
                cells.add(new SlotCell(x, y, inventory.getItem(slot), false, ""));
            }
        }

        int mainBlockH = 3 * SLOT_SIZE + 2 * SLOT_GAP;
        int hotbarLabelY = mainStartY + mainBlockH + sectionGap;
        int hotbarRowY = hotbarLabelY + labelGap;
        for (int col = 0; col < GRID_COLS; col++) {
            int x = gridX + col * (SLOT_SIZE + SLOT_GAP);
            cells.add(new SlotCell(x, hotbarRowY, inventory.getItem(col), true, ""));
        }

        return cells;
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

        if (activeTab == Tab.INVENTORY) {
            guiGraphics.fill(RenderPipelines.GUI, invTabX + 1, tabBtnY + 18, invTabX + invTabW - 1, tabBtnY + 20, CfmTheme.ACCENT_CYAN);
            renderInventoryTab(guiGraphics, mouseX, mouseY);
        } else {
            guiGraphics.fill(RenderPipelines.GUI, allTabX + 1, tabBtnY + 18, allTabX + allTabW - 1, tabBtnY + 20, CfmTheme.ACCENT_CYAN);
            renderAllItemsTab(guiGraphics, mouseX, mouseY);
        }
    }

    private void renderInventoryTab(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int innerX = modalX + 12;
        int innerW = modalW - 24;
        CfmTheme.drawPanel(guiGraphics, innerX, contentTop, innerW, contentBottom - contentTop, CfmTheme.PANEL_INNER_BG, CfmTheme.BORDER_SUBTLE);

        List<SlotCell> cells = buildInventoryCells();
        int nonEmptyCount = 0;
        for (SlotCell cell : cells) {
            if (!cell.stack().isEmpty()) {
                nonEmptyCount++;
            }
        }
        String countBadge = nonEmptyCount + " items";
        int countW = font.width(countBadge) + 8;
        CfmTheme.drawBadge(guiGraphics, font, countBadge, modalX + modalW - countW - 12, modalY + 8, 0xCC112030, CfmTheme.BORDER_STRONG, CfmTheme.ACCENT_CYAN);

        int gridX = modalX + (modalW - GRID_WIDTH) / 2;
        int availableH = contentBottom - contentTop;
        int sectionGap = availableH >= 190 ? 11 : 6;
        int labelGap = 11;

        int equipLabelY = contentTop + (availableH >= 190 ? 10 : 5);
        int equipRowY = equipLabelY + labelGap;
        int mainLabelY = equipRowY + SLOT_SIZE + sectionGap;
        int mainStartY = mainLabelY + labelGap;
        int mainBlockH = 3 * SLOT_SIZE + 2 * SLOT_GAP;
        int hotbarLabelY = mainStartY + mainBlockH + sectionGap;

        guiGraphics.drawString(font, Component.translatable("cfm.editor.picker_inv_equipment"), gridX, equipLabelY, CfmTheme.TEXT_MUTED, false);
        String offhandLabel = Component.translatable("cfm.editor.picker_inv_offhand").getString();
        guiGraphics.drawString(font, offhandLabel, gridX + GRID_WIDTH - font.width(offhandLabel), equipLabelY, CfmTheme.TEXT_MUTED, false);
        guiGraphics.drawString(font, Component.translatable("cfm.editor.picker_inv_main"), gridX, mainLabelY, CfmTheme.TEXT_MUTED, false);
        guiGraphics.drawString(font, Component.translatable("cfm.editor.picker_inv_hotbar"), gridX, hotbarLabelY, CfmTheme.ACCENT_CYAN, false);

        ItemStack hoveredStack = ItemStack.EMPTY;
        for (SlotCell cell : cells) {
            boolean hasItem = !cell.stack().isEmpty();
            boolean hovered = mouseX >= cell.x() && mouseX < cell.x() + SLOT_SIZE
                && mouseY >= cell.y() && mouseY < cell.y() + SLOT_SIZE;
            int fill = hasItem
                ? (hovered ? CfmTheme.SURFACE_HOVER : CfmTheme.SURFACE_BG)
                : CfmTheme.SURFACE_EMPTY;
            int border = hasItem && hovered
                ? CfmTheme.ACCENT_CYAN
                : (cell.highlightBorder() ? 0x6638BDF8 : CfmTheme.BORDER_SUBTLE);
            CfmTheme.drawPanel(guiGraphics, cell.x(), cell.y(), SLOT_SIZE, SLOT_SIZE, fill, border);

            if (hasItem) {
                guiGraphics.renderFakeItem(cell.stack(), cell.x() + 3, cell.y() + 3);
                guiGraphics.renderItemDecorations(font, cell.stack(), cell.x() + 3, cell.y() + 3);
                if (hovered) {
                    hoveredStack = cell.stack();
                }
            } else if (!cell.emptyTag().isBlank()) {
                int tx = cell.x() + (SLOT_SIZE - font.width(cell.emptyTag())) / 2;
                int ty = cell.y() + (SLOT_SIZE - font.lineHeight) / 2;
                guiGraphics.drawString(font, cell.emptyTag(), tx, ty, 0x558FA3B8, false);
            }
        }

        if (nonEmptyCount == 0) {
            int hintY = Math.min(contentBottom - 14, hotbarLabelY + labelGap + SLOT_SIZE + 8);
            guiGraphics.drawCenteredString(font, Component.translatable("cfm.editor.picker_inv_empty"), width / 2, hintY, CfmTheme.TEXT_MUTED);
        }

        if (!hoveredStack.isEmpty()) {
            guiGraphics.setTooltipForNextFrame(font, hoveredStack, mouseX, mouseY);
        }
    }

    private void renderAllItemsTab(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        String countBadge = filteredItems.size() + " / " + allItems.size();
        int countW = font.width(countBadge) + 8;
        CfmTheme.drawBadge(guiGraphics, font, countBadge, modalX + modalW - countW - 12, modalY + 8, 0xCC112030, CfmTheme.BORDER_STRONG, CfmTheme.TEXT_SECONDARY);

        int innerX = modalX + 12;
        int innerW = modalW - 24;
        CfmTheme.drawPanel(guiGraphics, innerX, listTop, innerW, listBottom - listTop, CfmTheme.PANEL_INNER_BG, CfmTheme.BORDER_SUBTLE);

        int rows = visibleRows();
        int maxOffset = Math.max(0, filteredItems.size() - rows);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxOffset));

        for (int row = 0; row < rows; row++) {
            int index = scrollOffset + row;
            if (index >= filteredItems.size()) {
                break;
            }
            ItemOption option = filteredItems.get(index);
            int rowY = listTop + row * ROW_HEIGHT;
            boolean hovered = mouseX >= innerX + 2 && mouseX < innerX + innerW - 8
                && mouseY >= rowY + 1 && mouseY < rowY + ROW_HEIGHT - 1;
            int rowFill = hovered ? CfmTheme.SURFACE_HOVER : (row % 2 == 0 ? CfmTheme.SURFACE_BG : 0xB8121B28);
            CfmTheme.drawPanel(guiGraphics, innerX + 3, rowY + 1, innerW - 10, ROW_HEIGHT - 2, rowFill, hovered ? CfmTheme.BORDER_FOCUSED : CfmTheme.BORDER_SUBTLE);
            if (hovered) {
                guiGraphics.fill(RenderPipelines.GUI, innerX + 3, rowY + 2, innerX + 5, rowY + ROW_HEIGHT - 2, CfmTheme.ACCENT_CYAN);
            }

            int textX = innerX + 10;
            Item item = BuiltinActionProviders.resolveItem(option.id());
            if (item != Items.AIR) {
                guiGraphics.renderFakeItem(new ItemStack(item), innerX + 7, rowY + 4);
                textX = innerX + 28;
            }

            int available = Math.max(30, innerW - (textX - innerX) - 16);
            String label = font.plainSubstrByWidth(option.label(), available);
            guiGraphics.drawString(font, label, textX, rowY + 8, CfmTheme.TEXT_PRIMARY, true);

            int remaining = available - font.width(label) - 10;
            if (remaining > 36) {
                String sub = font.plainSubstrByWidth(option.id(), remaining);
                int subX = innerX + innerW - 14 - font.width(sub);
                guiGraphics.drawString(font, sub, subX, rowY + 8, CfmTheme.TEXT_MUTED, false);
            }
        }

        CfmTheme.drawScrollbar(guiGraphics, innerX + innerW - 5, listTop + 3, listBottom - 3, filteredItems.size(), rows, scrollOffset);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (activeTab == Tab.ALL_ITEMS) {
            int maxOffset = Math.max(0, filteredItems.size() - visibleRows());
            int delta = verticalAmount > 0 ? -3 : 3;
            scrollOffset = Math.max(0, Math.min(scrollOffset + delta, maxOffset));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (super.mouseClicked(event, isDoubleClick)) {
            return true;
        }
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }

        if (activeTab == Tab.INVENTORY) {
            for (SlotCell cell : buildInventoryCells()) {
                if (!cell.stack().isEmpty()
                    && event.x() >= cell.x() && event.x() < cell.x() + SLOT_SIZE
                    && event.y() >= cell.y() && event.y() < cell.y() + SLOT_SIZE) {
                    selectInventoryStack(cell.stack());
                    return true;
                }
            }
            return false;
        }

        int innerX = modalX + 12;
        int innerW = modalW - 24;
        if (event.x() >= innerX && event.x() < innerX + innerW - 6 && event.y() >= listTop && event.y() < listBottom) {
            int row = (int) ((event.y() - listTop) / ROW_HEIGHT);
            int index = scrollOffset + row;
            if (index >= 0 && index < filteredItems.size()) {
                ItemOption option = filteredItems.get(index);
                onSelected.accept(new PickedItem(option.id(), "", option.label()));
                onClose();
                return true;
            }
        }
        return false;
    }

    private void selectInventoryStack(ItemStack stack) {
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        HolderLookup.Provider registries = minecraft != null && minecraft.level != null
            ? minecraft.level.registryAccess()
            : null;
        String itemData = ItemStackSnapshot.encodeComponents(stack, registries);
        String displayName = stack.getHoverName().getString();
        onSelected.accept(new PickedItem(itemId, itemData, displayName));
        onClose();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
