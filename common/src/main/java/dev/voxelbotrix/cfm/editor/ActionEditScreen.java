package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.action.builtin.ItemStackSnapshot;
import dev.voxelbotrix.cfm.action.builtin.ItemUseMode;
import dev.voxelbotrix.cfm.api.ActionPayload;
import dev.voxelbotrix.cfm.api.CfmActionProvider;
import dev.voxelbotrix.cfm.api.CfmActionRegistry;
import dev.voxelbotrix.cfm.config.CategoryCatalog;
import dev.voxelbotrix.cfm.config.MenuItemRecord;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

public final class ActionEditScreen extends Screen {
    private static final int MAX_LABEL_LENGTH = 64;
    private static final int MAX_IDENTIFIER_LENGTH = 128;
    private static final int MAX_COMMAND_LENGTH = 256;
    private static final int ICON_BUTTON_SIZE = 20;
    private static final int ACTION_MODE_LABEL_WIDTH = 104;
    private static final int DROPDOWN_ROW_HEIGHT = 20;
    private static final int DROPDOWN_DELETE_SIZE = 16;
    private static final int MAX_VISIBLE_DROPDOWN_CATEGORIES = 5;

    private static final List<String> BUILTIN_ACTION_TYPES = List.of(
        BuiltinActionIds.KEYBIND,
        BuiltinActionIds.ITEM_USE,
        BuiltinActionIds.COMMAND
    );

    public interface CategoryController {
        List<String> customCategories();

        int entryCount(String category);

        boolean existsIgnoreCase(String name);

        void onCreateCategory(String name, String iconId);

        void onDeleteCategory(String name);
    }

    private final Screen parent;
    private final CfmActionRegistry registry;
    private final CategoryController categoryController;
    private final BiConsumer<String, MenuItemRecord> onApply;
    private final Runnable onDelete;
    private final ActionPayload originalPayload;
    private final boolean unknownProviderRecord;
    private final boolean editingCategoryFolder;

    private String selectedCategory;
    private boolean categoryDropdownOpen;
    private int dropdownScrollOffset;

    private String draftLabel;
    private String draftIcon;
    private String draftIconData;
    private String draftType;
    private String draftItem;
    private String draftItemData;
    private ItemUseMode draftItemMode;
    private String draftKey;
    private boolean draftKeyToggle;
    private String draftCommand;
    private boolean draftClipboard;
    private boolean draftChat;
    private String draftCategoryTarget;
    private String validationError = "";

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int catBtnX;
    private int catBtnY;
    private int catBtnW;
    private int iconBtnX;
    private int iconBtnY;
    private int paramLabelY;
    private int actionModeRowY;
    private int actionModeDescY;
    private int warningBoxY;

    private EditBox labelBox;
    private EditBox primaryParamBox;

    public ActionEditScreen(
        Screen parent,
        CfmActionRegistry registry,
        CategoryController categoryController,
        String initialCategory,
        MenuItemRecord initialRecord,
        BiConsumer<String, MenuItemRecord> onApply
    ) {
        this(parent, registry, categoryController, initialCategory, initialRecord, onApply, null);
    }

    public ActionEditScreen(
        Screen parent,
        CfmActionRegistry registry,
        CategoryController categoryController,
        String initialCategory,
        MenuItemRecord initialRecord,
        BiConsumer<String, MenuItemRecord> onApply,
        Runnable onDelete
    ) {
        super(Component.translatable(initialRecord == null ? "cfm.editor.add_action_title" : "cfm.editor.edit_action_title"));
        this.parent = parent;
        this.registry = Objects.requireNonNull(registry, "registry");
        this.categoryController = Objects.requireNonNull(categoryController, "categoryController");
        this.onApply = Objects.requireNonNull(onApply, "onApply");
        this.onDelete = onDelete;
        this.selectedCategory = initialCategory == null || initialCategory.isBlank()
            ? CategoryCatalog.ROOT_CATEGORY
            : initialCategory.trim();

        if (initialRecord == null) {
            this.draftLabel = "";
            this.draftIcon = "";
            this.draftIconData = "";
            this.draftType = BuiltinActionIds.KEYBIND;
            this.originalPayload = ActionPayload.empty();
            this.editingCategoryFolder = false;
            this.unknownProviderRecord = false;
            this.draftItem = "";
            this.draftItemData = "";
            this.draftItemMode = ItemUseMode.DEFAULT;
            this.draftKey = "";
            this.draftKeyToggle = false;
            this.draftCommand = "";
            this.draftClipboard = false;
            this.draftChat = false;
            this.draftCategoryTarget = "";
        } else {
            this.draftLabel = initialRecord.label();
            this.draftIcon = initialRecord.icon();
            this.draftType = initialRecord.actionType();
            this.originalPayload = initialRecord.payload();
            this.editingCategoryFolder = BuiltinActionIds.CATEGORY.equals(draftType);
            this.unknownProviderRecord = !editingCategoryFolder
                && !BUILTIN_ACTION_TYPES.contains(draftType)
                && registry.find(draftType).isEmpty();
            this.draftItem = originalPayload.getString("item").orElse("");
            this.draftItemData = originalPayload.getString("itemData").orElse("");
            this.draftIconData = originalPayload.getString("iconData").orElse("");
            this.draftItemMode = ItemUseMode.fromId(originalPayload.getString("itemMode").orElse(""));
            this.draftKey = originalPayload.getString("key").orElse("");
            this.draftKeyToggle = originalPayload.getBoolean("toggle", false);
            this.draftCommand = originalPayload.getString("command").orElse("");
            this.draftClipboard = originalPayload.getBoolean("clipboard", false);
            this.draftChat = !this.draftClipboard && originalPayload.getBoolean("chat", false);
            this.draftCategoryTarget = originalPayload.getString("category").orElse("");
        }
    }

    private boolean isEditingItemUse() {
        return !unknownProviderRecord && !editingCategoryFolder && BuiltinActionIds.ITEM_USE.equals(draftType);
    }

    @Override
    protected void init() {
        clearWidgets();
        if (!CategoryCatalog.ROOT_CATEGORY.equals(selectedCategory)
            && !categoryController.customCategories().contains(selectedCategory)) {
            selectedCategory = CategoryCatalog.ROOT_CATEGORY;
        }

        modalW = Math.min(464, width - 24);
        modalH = Math.min(isEditingItemUse() ? 248 : 228, height - 20);
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        Component modeButtonLabel = Component.translatable("cfm.editor.mode_button", actionTypeDisplayName(draftType));
        int modeBtnWidth = Math.max(90, Math.min(134, font.width(modeButtonLabel) + 16));
        int modeBtnX = modalX + modalW - modeBtnWidth - 8;
        Button typeButton = Button.builder(
            modeButtonLabel,
            button -> {
                categoryDropdownOpen = false;
                cycleActionType();
                init();
            }
        ).bounds(modeBtnX, modalY + 5, modeBtnWidth, 20).build();
        typeButton.active = !unknownProviderRecord && !editingCategoryFolder;
        addRenderableWidget(typeButton);

        String tag = unknownProviderRecord ? "UNKNOWN" : CfmTheme.actionTypeTag(draftType);
        int leftHeaderEnd = modalX + 12 + font.width(tag) + 8 + 6 + font.width(title) + 8;
        int maxCatBtnW = Math.max(96, Math.min(156, modeBtnX - leftHeaderEnd - 6));
        String addCatLabel = Component.translatable("cfm.editor.add_category_dropdown").getString();
        String prefix = Component.translatable("cfm.editor.category_dropdown_prefix").getString();
        String noneLabel = Component.translatable("cfm.editor.category_none").getString();
        int preferredCatW = Math.max(138, Math.max(font.width(addCatLabel) + 18, font.width(prefix + noneLabel + " ▾") + 16));
        catBtnW = Math.min(maxCatBtnW, preferredCatW);
        catBtnX = modeBtnX - catBtnW - 6;
        catBtnY = modalY + 5;
        Button categoryButton = Button.builder(
            Component.empty(),
            button -> {
                categoryDropdownOpen = !categoryDropdownOpen;
                dropdownScrollOffset = 0;
            }
        ).bounds(catBtnX, catBtnY, catBtnW, 20).build();
        categoryButton.active = !editingCategoryFolder;
        addRenderableWidget(categoryButton);

        int innerX = modalX + 16;
        int innerW = modalW - 32;
        int pickButtonWidth = 72;
        int y = modalY + 50;

        int labelBoxWidth = Math.max(80, innerW - ICON_BUTTON_SIZE - 6);
        labelBox = new EditBox(font, innerX, y, labelBoxWidth, 20, Component.translatable("cfm.editor.field_label"));
        labelBox.setMaxLength(MAX_LABEL_LENGTH);
        labelBox.setValue(draftLabel);
        labelBox.setResponder(value -> draftLabel = value);
        addRenderableWidget(labelBox);

        iconBtnX = innerX + innerW - ICON_BUTTON_SIZE;
        iconBtnY = y;
        y += 40;

        paramLabelY = y - 11;
        actionModeRowY = -1;
        actionModeDescY = -1;
        primaryParamBox = null;
        if (unknownProviderRecord || editingCategoryFolder) {
            warningBoxY = y;
        } else if (BuiltinActionIds.ITEM_USE.equals(draftType)) {
            primaryParamBox = new EditBox(font, innerX, y, innerW - pickButtonWidth - 6, 20, Component.translatable("cfm.editor.field_item"));
            primaryParamBox.setMaxLength(MAX_IDENTIFIER_LENGTH);
            primaryParamBox.setValue(draftItem);
            primaryParamBox.setResponder(value -> {
                if (!Objects.equals(value, draftItem)) {
                    draftItemData = "";
                }
                draftItem = value;
            });
            addRenderableWidget(primaryParamBox);
            addRenderableWidget(Button.builder(Component.translatable("cfm.editor.pick_item"), button -> {
                if (minecraft != null) {
                    minecraft.setScreen(InventoryItemPickerScreen.forInventory(this, picked -> {
                        draftItem = picked.itemId();
                        draftItemData = picked.itemData();
                        draftIcon = picked.itemId();
                        draftIconData = picked.itemData();
                        if (draftLabel == null || draftLabel.isBlank()) {
                            draftLabel = picked.displayName();
                        }
                    }));
                }
            }).bounds(innerX + innerW - pickButtonWidth, y, pickButtonWidth, 20).build());

            y += 28;
            actionModeRowY = y;
            int modeCycleX = innerX + ACTION_MODE_LABEL_WIDTH + 6;
            int modeCycleW = Math.max(96, innerW - ACTION_MODE_LABEL_WIDTH - 6);
            addRenderableWidget(Button.builder(
                Component.translatable(draftItemMode.labelKey()),
                button -> {
                    draftItemMode = draftItemMode.next();
                    init();
                }
            ).bounds(modeCycleX, actionModeRowY, modeCycleW, 20).build());

            actionModeDescY = actionModeRowY + 26;
            warningBoxY = actionModeDescY + 46;
        } else if (BuiltinActionIds.KEYBIND.equals(draftType)) {
            primaryParamBox = new EditBox(font, innerX, y, innerW - pickButtonWidth - 6, 20, Component.translatable("cfm.editor.field_key"));
            primaryParamBox.setMaxLength(MAX_IDENTIFIER_LENGTH);
            primaryParamBox.setValue(draftKey);
            primaryParamBox.setResponder(value -> draftKey = value);
            addRenderableWidget(primaryParamBox);
            addRenderableWidget(Button.builder(Component.translatable("cfm.editor.pick_key"), button -> {
                if (minecraft != null) {
                    minecraft.setScreen(PickerScreen.forKeybinds(this, chosen -> draftKey = chosen));
                }
            }).bounds(innerX + innerW - pickButtonWidth, y, pickButtonWidth, 20).build());
            y += 26;
            addRenderableWidget(Button.builder(
                Component.translatable(draftKeyToggle ? "cfm.editor.key_toggle_on" : "cfm.editor.key_toggle_off"),
                button -> {
                    draftKeyToggle = !draftKeyToggle;
                    init();
                }
            ).bounds(innerX, y, innerW, 20).build());
            warningBoxY = y + 28;
        } else if (BuiltinActionIds.COMMAND.equals(draftType)) {
            primaryParamBox = new EditBox(font, innerX, y, innerW, 20, Component.translatable("cfm.editor.field_command"));
            primaryParamBox.setMaxLength(MAX_COMMAND_LENGTH);
            primaryParamBox.setValue(draftCommand);
            primaryParamBox.setResponder(value -> draftCommand = value);
            addRenderableWidget(primaryParamBox);
            y += 26;
            int half = (innerW - 6) / 2;
            addRenderableWidget(Button.builder(
                Component.translatable(draftClipboard ? "cfm.editor.clipboard_on" : "cfm.editor.clipboard_off"),
                button -> {
                    draftClipboard = !draftClipboard;
                    if (draftClipboard) {
                        draftChat = false;
                    }
                    init();
                }
            ).bounds(innerX, y, half, 20).build());
            addRenderableWidget(Button.builder(
                Component.translatable(draftChat ? "cfm.editor.chat_on" : "cfm.editor.chat_off"),
                button -> {
                    draftChat = !draftChat;
                    if (draftChat) {
                        draftClipboard = false;
                    }
                    init();
                }
            ).bounds(innerX + half + 6, y, innerW - half - 6, 20).build());
            warningBoxY = y + 28;
        } else {
            warningBoxY = y;
        }

        int footerY = modalY + modalH - 28;
        int cancelX = modalX + modalW - 216;
        int applyX = modalX + modalW - 118;
        int deleteW = Math.min(92, Math.max(60, cancelX - innerX - 8));
        Component deleteLabel = onDelete != null
            ? Component.translatable("cfm.editor.delete_btn").withColor(CfmTheme.ACCENT_RED)
            : Component.translatable("cfm.editor.delete_btn");
        Button deleteButton = Button.builder(deleteLabel, button -> deleteAndClose())
            .bounds(innerX, footerY, deleteW, 20)
            .build();
        deleteButton.active = onDelete != null;
        addRenderableWidget(deleteButton);

        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds(cancelX, footerY, 92, 20)
            .build());
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.apply"), button -> applyAndClose())
            .bounds(applyX, footerY, 102, 20)
            .build());
    }

    private Component actionTypeDisplayName(String actionType) {
        if (actionType == null || actionType.isBlank()) {
            return Component.literal("");
        }
        return switch (actionType) {
            case BuiltinActionIds.ITEM_USE -> Component.translatable("cfm.editor.type_item_use");
            case BuiltinActionIds.KEYBIND -> Component.translatable("cfm.editor.type_keybind");
            case BuiltinActionIds.COMMAND -> Component.translatable("cfm.editor.type_command");
            case BuiltinActionIds.CATEGORY -> Component.translatable("cfm.editor.type_category");
            default -> Component.literal(actionType);
        };
    }

    private void cycleActionType() {
        List<String> types = new ArrayList<>(BUILTIN_ACTION_TYPES);
        for (CfmActionProvider provider : registry.providers()) {
            String id = provider.actionTypeId();
            if (!BuiltinActionIds.CATEGORY.equals(id) && !types.contains(id)) {
                types.add(id);
            }
        }
        int current = types.indexOf(draftType);
        draftType = types.get((current + 1) % types.size());
        validationError = "";
    }

    private void applyAndClose() {
        String trimmedLabel = draftLabel == null ? "" : draftLabel.trim();
        if (trimmedLabel.isBlank()) {
            validationError = Component.translatable("cfm.editor.err_label_blank").getString();
            return;
        }
        String trimmedIcon = draftIcon == null ? "" : draftIcon.trim();
        if (!trimmedIcon.isBlank() && BuiltinActionProviders.resolveItem(trimmedIcon) == Items.AIR) {
            validationError = Component.translatable("cfm.editor.err_icon_invalid").getString();
            return;
        }
        String trimmedIconData = trimmedIcon.isBlank() || draftIconData == null ? "" : draftIconData.trim();

        ActionPayload payload;
        if (unknownProviderRecord) {
            payload = originalPayload;
        } else if (editingCategoryFolder) {
            Map<String, Object> fields = new LinkedHashMap<>(originalPayload.fields());
            if (!trimmedIconData.isBlank()) {
                fields.put("iconData", trimmedIconData);
            } else {
                fields.remove("iconData");
            }
            payload = ActionPayload.of(fields);
        } else if (BuiltinActionIds.ITEM_USE.equals(draftType)) {
            String item = draftItem == null ? "" : draftItem.trim();
            if (BuiltinActionProviders.resolveItem(item) == Items.AIR) {
                validationError = Component.translatable("cfm.editor.err_item_invalid").getString();
                return;
            }
            String trimmedItemData = draftItemData == null ? "" : draftItemData.trim();
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("item", item);
            if (!trimmedItemData.isBlank()) {
                fields.put("itemData", trimmedItemData);
            }
            if (draftItemMode != null && draftItemMode != ItemUseMode.DEFAULT) {
                fields.put("itemMode", draftItemMode.id());
            }
            if (!trimmedIconData.isBlank() && (!trimmedIcon.equals(item) || !trimmedIconData.equals(trimmedItemData))) {
                fields.put("iconData", trimmedIconData);
            }
            payload = ActionPayload.of(fields);
        } else if (BuiltinActionIds.KEYBIND.equals(draftType)) {
            String key = draftKey == null ? "" : draftKey.trim();
            if (key.isBlank()) {
                validationError = Component.translatable("cfm.editor.err_key_blank").getString();
                return;
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("key", key);
            fields.put("toggle", draftKeyToggle);
            if (!trimmedIconData.isBlank()) {
                fields.put("iconData", trimmedIconData);
            }
            payload = ActionPayload.of(fields);
        } else if (BuiltinActionIds.COMMAND.equals(draftType)) {
            String cmd = draftCommand == null ? "" : draftCommand.trim();
            if (cmd.isBlank()) {
                validationError = Component.translatable("cfm.editor.err_command_blank").getString();
                return;
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("command", cmd);
            fields.put("clipboard", draftClipboard);
            if (draftChat && !draftClipboard) {
                fields.put("chat", true);
            }
            if (!trimmedIconData.isBlank()) {
                fields.put("iconData", trimmedIconData);
            }
            payload = ActionPayload.of(fields);
        } else {
            payload = originalPayload;
        }

        onApply.accept(selectedCategory, new MenuItemRecord(trimmedLabel, trimmedIcon, draftType, payload));
        onClose();
    }

    private void deleteAndClose() {
        if (onDelete == null) {
            return;
        }
        categoryDropdownOpen = false;
        if (editingCategoryFolder
            && !draftCategoryTarget.isBlank()
            && categoryController.customCategories().contains(draftCategoryTarget)
            && minecraft != null) {
            int shortcutCount = categoryController.entryCount(draftCategoryTarget);
            minecraft.setScreen(new CategoryDeleteConfirmScreen(
                this,
                draftCategoryTarget,
                shortcutCount,
                () -> {
                    categoryController.onDeleteCategory(draftCategoryTarget);
                    onClose();
                }
            ));
            return;
        }
        onDelete.run();
        onClose();
    }

    private DropdownGeometry dropdownGeometry(List<String> categories) {
        int visibleCategoryRows = Math.min(MAX_VISIBLE_DROPDOWN_CATEGORIES, categories.size());
        int totalHeight = 2 + DROPDOWN_ROW_HEIGHT + visibleCategoryRows * DROPDOWN_ROW_HEIGHT + 1 + DROPDOWN_ROW_HEIGHT + 2;
        return new DropdownGeometry(catBtnX, catBtnY + 21, catBtnW, totalHeight, visibleCategoryRows);
    }

    private boolean isPointInIconButton(double mouseX, double mouseY) {
        return mouseX >= iconBtnX
            && mouseX < iconBtnX + ICON_BUTTON_SIZE
            && mouseY >= iconBtnY
            && mouseY < iconBtnY + ICON_BUTTON_SIZE;
    }

    private boolean isPointInCategoryButton(double mouseX, double mouseY) {
        return mouseX >= catBtnX
            && mouseX < catBtnX + catBtnW
            && mouseY >= catBtnY
            && mouseY < catBtnY + 20;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (categoryDropdownOpen && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            categoryDropdownOpen = false;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (categoryDropdownOpen) {
            List<String> categories = categoryController.customCategories();
            int maxOffset = Math.max(0, categories.size() - MAX_VISIBLE_DROPDOWN_CATEGORIES);
            if (maxOffset > 0) {
                int delta = verticalAmount > 0 ? -1 : 1;
                dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset + delta, maxOffset));
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (categoryDropdownOpen) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (isPointInCategoryButton(event.x(), event.y())) {
                    categoryDropdownOpen = false;
                    return true;
                }
                if (handleDropdownClick(event.x(), event.y())) {
                    return true;
                }
            }
            categoryDropdownOpen = false;
            return true;
        }

        if (isPointInIconButton(event.x(), event.y())) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (minecraft != null) {
                    minecraft.setScreen(InventoryItemPickerScreen.forInventory(this, picked -> {
                        draftIcon = picked.itemId();
                        draftIconData = picked.itemData();
                    }));
                }
                return true;
            }
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                draftIcon = "";
                draftIconData = "";
                return true;
            }
        }
        return super.mouseClicked(event, isDoubleClick);
    }

    private boolean handleDropdownClick(double mouseX, double mouseY) {
        List<String> categories = categoryController.customCategories();
        DropdownGeometry geom = dropdownGeometry(categories);
        if (mouseX < geom.x() || mouseX >= geom.x() + geom.width()
            || mouseY < geom.y() || mouseY >= geom.y() + geom.height()) {
            return false;
        }

        int noneRowY = geom.y() + 2;
        if (mouseY >= noneRowY && mouseY < noneRowY + DROPDOWN_ROW_HEIGHT) {
            selectedCategory = CategoryCatalog.ROOT_CATEGORY;
            categoryDropdownOpen = false;
            init();
            return true;
        }

        int listStartY = noneRowY + DROPDOWN_ROW_HEIGHT;
        int maxOffset = Math.max(0, categories.size() - geom.visibleCategoryRows());
        dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset, maxOffset));
        for (int row = 0; row < geom.visibleCategoryRows(); row++) {
            int rowY = listStartY + row * DROPDOWN_ROW_HEIGHT;
            if (mouseY >= rowY && mouseY < rowY + DROPDOWN_ROW_HEIGHT) {
                String categoryName = categories.get(dropdownScrollOffset + row);
                int delX = geom.x() + geom.width() - DROPDOWN_DELETE_SIZE - 4;
                int delY = rowY + (DROPDOWN_ROW_HEIGHT - DROPDOWN_DELETE_SIZE) / 2;
                categoryDropdownOpen = false;
                if (mouseX >= delX && mouseX < delX + DROPDOWN_DELETE_SIZE
                    && mouseY >= delY && mouseY < delY + DROPDOWN_DELETE_SIZE) {
                    openDeleteCategoryConfirmation(categoryName);
                } else {
                    selectedCategory = categoryName;
                    init();
                }
                return true;
            }
        }

        int addRowY = listStartY + geom.visibleCategoryRows() * DROPDOWN_ROW_HEIGHT + 1;
        if (mouseY >= addRowY && mouseY < addRowY + DROPDOWN_ROW_HEIGHT) {
            categoryDropdownOpen = false;
            openCreateCategoryPopup();
            return true;
        }

        return true;
    }

    private void openCreateCategoryPopup() {
        if (minecraft == null) {
            return;
        }
        minecraft.setScreen(new CategoryCreateScreen(
            this,
            categoryController::existsIgnoreCase,
            (name, iconId) -> {
                categoryController.onCreateCategory(name, iconId);
                selectedCategory = name;
            }
        ));
    }

    private void openDeleteCategoryConfirmation(String categoryName) {
        if (minecraft == null) {
            return;
        }
        int shortcutCount = categoryController.entryCount(categoryName);
        minecraft.setScreen(new CategoryDeleteConfirmScreen(
            this,
            categoryName,
            shortcutCount,
            () -> {
                categoryController.onDeleteCategory(categoryName);
                if (categoryName.equals(selectedCategory)) {
                    selectedCategory = CategoryCatalog.ROOT_CATEGORY;
                }
            }
        ));
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 30, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 30, modalX + modalW - 1, modalY + 31, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 30, CfmTheme.actionTypeAccent(draftType));
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + modalH - 35, modalX + modalW - 1, modalY + modalH - 34, CfmTheme.BORDER_SUBTLE);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int innerX = modalX + 16;
        int innerW = modalW - 32;

        String tag = unknownProviderRecord ? "UNKNOWN" : CfmTheme.actionTypeTag(draftType);
        int tagAccent = unknownProviderRecord ? CfmTheme.ACCENT_RED : CfmTheme.actionTypeAccent(draftType);
        int badgeW = CfmTheme.drawBadge(guiGraphics, font, tag, modalX + 12, modalY + 9, 0xCC0D1824, CfmTheme.withAlpha(tagAccent, 0.7f), tagAccent);
        guiGraphics.drawString(font, title, modalX + 18 + badgeW, modalY + 11, CfmTheme.TEXT_PRIMARY, true);

        renderCategoryButtonContent(guiGraphics);

        guiGraphics.drawString(font, Component.translatable("cfm.editor.field_label"), innerX, modalY + 39, CfmTheme.TEXT_SECONDARY, false);

        boolean iconHovered = !categoryDropdownOpen && isPointInIconButton(mouseX, mouseY);
        int iconFill = iconHovered ? CfmTheme.SURFACE_HOVER : CfmTheme.ICON_WELL_BG;
        int iconBorder = iconHovered ? CfmTheme.BORDER_FOCUSED : CfmTheme.BORDER_STRONG;
        CfmTheme.drawPanel(guiGraphics, iconBtnX, iconBtnY, ICON_BUTTON_SIZE, ICON_BUTTON_SIZE, iconFill, iconBorder);
        String previewId = draftIcon.isBlank() && BuiltinActionIds.ITEM_USE.equals(draftType) ? draftItem : draftIcon;
        String previewData = !draftIconData.isBlank()
            ? draftIconData
            : (BuiltinActionIds.ITEM_USE.equals(draftType) && previewId.equals(draftItem) ? draftItemData : "");
        ItemStack previewStack = ItemStackSnapshot.resolveDisplayStack(previewId, previewData);
        if (!previewStack.isEmpty()) {
            guiGraphics.renderFakeItem(previewStack, iconBtnX + 2, iconBtnY + 2);
        } else {
            int qx = iconBtnX + (ICON_BUTTON_SIZE - font.width("?")) / 2;
            int qy = iconBtnY + (ICON_BUTTON_SIZE - font.lineHeight) / 2;
            guiGraphics.drawString(font, "?", qx, qy, iconHovered ? CfmTheme.ACCENT_CYAN : CfmTheme.TEXT_MUTED, false);
        }

        String paramLabel = switch (draftType) {
            case BuiltinActionIds.ITEM_USE -> Component.translatable("cfm.editor.field_item").getString();
            case BuiltinActionIds.KEYBIND -> Component.translatable("cfm.editor.field_key").getString();
            case BuiltinActionIds.COMMAND -> Component.translatable("cfm.editor.field_command").getString();
            default -> "";
        };
        if (!paramLabel.isBlank() && !unknownProviderRecord && !editingCategoryFolder) {
            guiGraphics.drawString(font, paramLabel, innerX, paramLabelY, CfmTheme.TEXT_SECONDARY, false);
            if (BuiltinActionIds.ITEM_USE.equals(draftType) && draftItemData != null && !draftItemData.isBlank()) {
                String customTag = Component.translatable("cfm.editor.custom_item_tag").getString();
                int tagX = innerX + font.width(paramLabel) + 6;
                CfmTheme.drawBadge(guiGraphics, font, customTag, tagX, paramLabelY - 2, 0xCC0D2234, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
            }
        }

        if (isEditingItemUse() && actionModeRowY >= 0) {
            renderItemUseModeSection(guiGraphics, innerX, innerW);
        }

        String callout = null;
        int calloutAccent = CfmTheme.ACCENT_AMBER;
        if (unknownProviderRecord) {
            callout = Component.translatable("cfm.editor.warn_unknown_provider", draftType).getString();
            calloutAccent = CfmTheme.ACCENT_RED;
        } else if (editingCategoryFolder) {
            callout = Component.translatable("cfm.editor.info_category_folder", draftCategoryTarget).getString();
            calloutAccent = CfmTheme.ACCENT_CYAN;
        }

        if (callout != null && warningBoxY + 24 < modalY + modalH - 36) {
            int boxBg = calloutAccent == CfmTheme.ACCENT_CYAN ? 0xCC0D1E2E : 0xCC241C10;
            CfmTheme.drawPanel(guiGraphics, innerX, warningBoxY, innerW, 22, boxBg, CfmTheme.withAlpha(calloutAccent, 0.7f));
            guiGraphics.fill(RenderPipelines.GUI, innerX, warningBoxY + 1, innerX + 3, warningBoxY + 21, calloutAccent);
            String clipped = font.plainSubstrByWidth(callout, innerW - 14);
            int textColor = calloutAccent == CfmTheme.ACCENT_RED
                ? CfmTheme.TEXT_ERROR
                : (calloutAccent == CfmTheme.ACCENT_CYAN ? CfmTheme.TEXT_SECONDARY : CfmTheme.TEXT_WARN);
            guiGraphics.drawString(font, clipped, innerX + 8, warningBoxY + 7, textColor, false);
        }

        if (!validationError.isBlank()) {
            String clippedError = font.plainSubstrByWidth(validationError, innerW);
            guiGraphics.drawCenteredString(font, Component.literal(clippedError), width / 2, modalY + modalH - 48, CfmTheme.TEXT_ERROR);
        }

        if (categoryDropdownOpen) {
            renderCategoryDropdown(guiGraphics, mouseX, mouseY);
        }
    }

    private void renderItemUseModeSection(GuiGraphics guiGraphics, int innerX, int innerW) {
        CfmTheme.drawPanel(guiGraphics, innerX, actionModeRowY, ACTION_MODE_LABEL_WIDTH, 20, CfmTheme.SURFACE_BG, CfmTheme.BORDER_SUBTLE);
        String modeTitle = Component.translatable("cfm.editor.action_mode").getString();
        String clippedTitle = font.plainSubstrByWidth(modeTitle, ACTION_MODE_LABEL_WIDTH - 10);
        int titleX = innerX + (ACTION_MODE_LABEL_WIDTH - font.width(clippedTitle)) / 2;
        int titleY = actionModeRowY + (20 - font.lineHeight) / 2;
        guiGraphics.drawString(font, clippedTitle, titleX, titleY, CfmTheme.TEXT_SECONDARY, false);

        int maxDescBottom = modalY + modalH - 52;
        int descH = Math.max(24, Math.min(42, maxDescBottom - actionModeDescY));
        if (actionModeDescY < 0 || descH < 20) {
            return;
        }
        int accent = switch (draftItemMode) {
            case DEFAULT -> CfmTheme.ACCENT_CYAN;
            case ONLY_TAKE -> CfmTheme.ACCENT_AMBER;
            case ONLY_USE -> CfmTheme.ACCENT_GREEN;
        };
        CfmTheme.drawPanel(guiGraphics, innerX, actionModeDescY, innerW, descH, CfmTheme.PANEL_INNER_BG, CfmTheme.withAlpha(accent, 0.55f));
        guiGraphics.fill(RenderPipelines.GUI, innerX, actionModeDescY + 1, innerX + 3, actionModeDescY + descH - 1, accent);

        Component fullDesc = Component.translatable(draftItemMode.labelKey())
            .withColor(accent)
            .append(Component.literal(": ").withColor(accent))
            .append(Component.translatable(draftItemMode.descriptionKey()).withColor(CfmTheme.TEXT_SECONDARY));
        List<FormattedCharSequence> lines = font.split(fullDesc, Math.max(40, innerW - 16));
        int maxLines = Math.max(1, (descH - 8) / (font.lineHeight + 1));
        int lineY = actionModeDescY + 5;
        for (int i = 0; i < Math.min(lines.size(), maxLines); i++) {
            guiGraphics.drawString(font, lines.get(i), innerX + 8, lineY, CfmTheme.TEXT_SECONDARY, false);
            lineY += font.lineHeight + 1;
        }
    }

    private void renderCategoryButtonContent(GuiGraphics guiGraphics) {
        String prefix = Component.translatable("cfm.editor.category_dropdown_prefix").getString();
        String catDisplay = CategoryCatalog.ROOT_CATEGORY.equals(selectedCategory)
            ? Component.translatable("cfm.editor.category_none").getString()
            : selectedCategory;
        String arrow = categoryDropdownOpen ? " ▴" : " ▾";
        int textColor = editingCategoryFolder ? 0xFFA0A0A0 : CfmTheme.TEXT_PRIMARY;
        int textY = catBtnY + (20 - font.lineHeight) / 2;

        int prefixX = catBtnX + 6;
        int prefixW = font.width(prefix);
        int arrowW = font.width(arrow);
        int arrowX = catBtnX + catBtnW - 6 - arrowW;
        int nameX = prefixX + prefixW;
        int nameMaxW = Math.max(12, arrowX - nameX);

        guiGraphics.drawString(font, prefix, prefixX, textY, textColor, true);
        CfmTheme.drawMarqueeText(guiGraphics, font, catDisplay, nameX, textY, nameMaxW, textColor, true);
        guiGraphics.drawString(font, arrow, arrowX, textY, textColor, true);
    }

    private void renderCategoryDropdown(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        List<String> categories = categoryController.customCategories();
        DropdownGeometry geom = dropdownGeometry(categories);
        int maxOffset = Math.max(0, categories.size() - geom.visibleCategoryRows());
        dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset, maxOffset));

        guiGraphics.fill(RenderPipelines.GUI, geom.x() - 2, geom.y() - 2, geom.x() + geom.width() + 2, geom.y() + geom.height() + 2, 0x70000000);
        CfmTheme.drawPanel(guiGraphics, geom.x(), geom.y(), geom.width(), geom.height(), 0xFA0C131D, CfmTheme.BORDER_FOCUSED);

        int noneRowY = geom.y() + 2;
        boolean noneSelected = CategoryCatalog.ROOT_CATEGORY.equals(selectedCategory);
        boolean noneHovered = mouseX >= geom.x() + 2 && mouseX < geom.x() + geom.width() - 2
            && mouseY >= noneRowY && mouseY < noneRowY + DROPDOWN_ROW_HEIGHT;
        if (noneSelected || noneHovered) {
            int bg = noneHovered ? CfmTheme.SURFACE_HOVER : 0xCC122234;
            guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, noneRowY, geom.x() + geom.width() - 2, noneRowY + DROPDOWN_ROW_HEIGHT, bg);
        }
        if (noneSelected) {
            guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, noneRowY + 2, geom.x() + 4, noneRowY + DROPDOWN_ROW_HEIGHT - 2, CfmTheme.ACCENT_CYAN);
        }
        String noneLabel = Component.translatable("cfm.editor.category_none").getString();
        guiGraphics.drawString(font, noneLabel, geom.x() + 9, noneRowY + 6, noneSelected ? CfmTheme.ACCENT_CYAN : CfmTheme.TEXT_PRIMARY, false);

        int listStartY = noneRowY + DROPDOWN_ROW_HEIGHT;
        for (int row = 0; row < geom.visibleCategoryRows(); row++) {
            String categoryName = categories.get(dropdownScrollOffset + row);
            int rowY = listStartY + row * DROPDOWN_ROW_HEIGHT;
            boolean selected = categoryName.equals(selectedCategory);
            boolean rowHovered = mouseX >= geom.x() + 2 && mouseX < geom.x() + geom.width() - 2
                && mouseY >= rowY && mouseY < rowY + DROPDOWN_ROW_HEIGHT;

            int delX = geom.x() + geom.width() - DROPDOWN_DELETE_SIZE - 4;
            int delY = rowY + (DROPDOWN_ROW_HEIGHT - DROPDOWN_DELETE_SIZE) / 2;
            boolean delHovered = mouseX >= delX && mouseX < delX + DROPDOWN_DELETE_SIZE
                && mouseY >= delY && mouseY < delY + DROPDOWN_DELETE_SIZE;

            if (selected || rowHovered) {
                int bg = rowHovered && !delHovered ? CfmTheme.SURFACE_HOVER : (selected ? 0xCC122234 : 0x00000000);
                if (bg != 0) {
                    guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, rowY, geom.x() + geom.width() - 2, rowY + DROPDOWN_ROW_HEIGHT, bg);
                }
            }
            if (selected) {
                guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, rowY + 2, geom.x() + 4, rowY + DROPDOWN_ROW_HEIGHT - 2, CfmTheme.ACCENT_CYAN);
            }

            int count = categoryController.entryCount(categoryName);
            String countText = "(" + count + ")";
            int countW = font.width(countText);
            int nameX = geom.x() + 9;
            int maxNameW = Math.max(16, (delX - countW - 8) - nameX);
            CfmTheme.drawMarqueeText(
                guiGraphics,
                font,
                categoryName,
                nameX,
                rowY + 6,
                maxNameW,
                selected ? CfmTheme.ACCENT_CYAN : CfmTheme.TEXT_PRIMARY,
                false
            );
            guiGraphics.drawString(font, countText, delX - countW - 5, rowY + 6, CfmTheme.TEXT_MUTED, false);

            int delFill = delHovered ? 0xDD4C161D : 0xAA161F2D;
            int delBorder = delHovered ? CfmTheme.ACCENT_RED : CfmTheme.BORDER_SUBTLE;
            int delText = delHovered ? CfmTheme.ACCENT_RED : CfmTheme.TEXT_MUTED;
            CfmTheme.drawPanel(guiGraphics, delX, delY, DROPDOWN_DELETE_SIZE, DROPDOWN_DELETE_SIZE, delFill, delBorder);
            int xGlyphX = delX + (DROPDOWN_DELETE_SIZE - font.width("✕")) / 2;
            int xGlyphY = delY + (DROPDOWN_DELETE_SIZE - font.lineHeight) / 2;
            guiGraphics.drawString(font, "✕", xGlyphX, xGlyphY, delText, false);
        }

        int dividerY = listStartY + geom.visibleCategoryRows() * DROPDOWN_ROW_HEIGHT;
        guiGraphics.fill(RenderPipelines.GUI, geom.x() + 4, dividerY, geom.x() + geom.width() - 4, dividerY + 1, CfmTheme.BORDER_SUBTLE);

        int addRowY = dividerY + 1;
        boolean addHovered = mouseX >= geom.x() + 2 && mouseX < geom.x() + geom.width() - 2
            && mouseY >= addRowY && mouseY < addRowY + DROPDOWN_ROW_HEIGHT;
        if (addHovered) {
            guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, addRowY, geom.x() + geom.width() - 2, addRowY + DROPDOWN_ROW_HEIGHT, CfmTheme.SURFACE_HOVER);
        }
        String addLabel = Component.translatable("cfm.editor.add_category_dropdown").getString();
        CfmTheme.drawMarqueeText(guiGraphics, font, addLabel, geom.x() + 9, addRowY + 6, Math.max(20, geom.width() - 16), CfmTheme.ACCENT_CYAN, true);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    private record DropdownGeometry(int x, int y, int width, int height, int visibleCategoryRows) {
    }
}
