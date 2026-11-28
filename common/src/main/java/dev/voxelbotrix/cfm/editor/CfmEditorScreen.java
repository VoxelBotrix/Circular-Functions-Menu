package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.action.builtin.ItemStackSnapshot;
import dev.voxelbotrix.cfm.action.builtin.ItemUseMode;
import dev.voxelbotrix.cfm.api.CfmActionRegistry;
import dev.voxelbotrix.cfm.config.CategoryCatalog;
import dev.voxelbotrix.cfm.config.MenuItemRecord;
import dev.voxelbotrix.cfm.config.ProfileContext;
import dev.voxelbotrix.cfm.config.ProfileScope;
import dev.voxelbotrix.cfm.config.ProfileStore;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import dev.voxelbotrix.cfm.menu.CfmNotice;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

public final class CfmEditorScreen extends Screen {
    private static final int ROW_HEIGHT = 28;
    private static final int HEADER_HEIGHT = 30;
    private static final int DROPDOWN_ROW_HEIGHT = 20;
    private static final int DROPDOWN_DELETE_SIZE = 16;
    private static final int MAX_VISIBLE_DROPDOWN_PROFILES = 6;
    private static final int MAX_SEARCH_LENGTH = 96;

    public enum ActionFilter {
        NONE("cfm.editor.filter.none", null),
        CATEGORY("cfm.editor.filter.category", BuiltinActionIds.CATEGORY),
        ITEM("cfm.editor.filter.item", BuiltinActionIds.ITEM_USE),
        KEY("cfm.editor.filter.key", BuiltinActionIds.KEYBIND),
        COMMAND("cfm.editor.filter.command", BuiltinActionIds.COMMAND);

        private final String labelKey;
        private final String actionTypeId;

        ActionFilter(String labelKey, String actionTypeId) {
            this.labelKey = labelKey;
            this.actionTypeId = actionTypeId;
        }

        public String labelKey() {
            return labelKey;
        }

        public ActionFilter next() {
            ActionFilter[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public boolean matches(MenuItemRecord record) {
            if (record == null) {
                return false;
            }
            return actionTypeId == null || actionTypeId.equals(record.actionType());
        }
    }

    private final Screen parentScreen;
    private final ProfileStore profileStore;
    private final CfmActionRegistry registry;
    private final ProfileContext activeContext;
    private final Consumer<String> onSavedCallback;

    private String activeProfileName;
    private boolean editedInScopedContext;
    private CategoryCatalog draftCatalog;
    private String selectedCategory;
    private final Deque<String> categoryHistory = new ArrayDeque<>();
    private String searchQuery = "";
    private ActionFilter activeFilter = ActionFilter.NONE;
    private int scrollOffset;
    private String statusBanner = "";
    private boolean statusIsError;

    private EditBox searchBox;
    private final List<Button> rowButtons = new ArrayList<>();

    private boolean profileDropdownOpen;
    private int dropdownScrollOffset;
    private List<ProfileStore.NamedProfile> cachedProfiles = List.of();

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int innerX;
    private int innerW;
    private int listTop;
    private int listBottom;
    private int profileBtnX;
    private int profileBtnY;
    private int profileBtnW;
    private int breadcrumbY;

    public CfmEditorScreen(
        Screen parentScreen,
        ProfileStore profileStore,
        CfmActionRegistry registry,
        ProfileContext activeContext,
        String initialProfileName,
        CategoryCatalog initialCatalog,
        String initialCategory,
        Consumer<String> onSavedCallback
    ) {
        super(Component.translatable("cfm.editor.title"));
        this.parentScreen = parentScreen;
        this.profileStore = Objects.requireNonNull(profileStore, "profileStore");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.activeContext = activeContext == null ? ProfileContext.global() : activeContext;
        this.activeProfileName = initialProfileName == null || initialProfileName.isBlank()
            ? ProfileStore.DEFAULT_PROFILE_NAME
            : initialProfileName.trim();
        this.editedInScopedContext = this.activeContext.scope() != ProfileScope.GLOBAL
            && ProfileStore.isLocalCustomProfile(this.activeProfileName);
        this.draftCatalog = initialCatalog == null ? CategoryCatalog.empty() : initialCatalog;
        this.selectedCategory = (initialCategory == null || !this.draftCatalog.hasCategory(initialCategory))
            ? CategoryCatalog.ROOT_CATEGORY
            : initialCategory;
        this.onSavedCallback = onSavedCallback == null ? name -> { } : onSavedCallback;
        refreshProfileList();
    }

    public static boolean matchesSearchAndFilter(MenuItemRecord record, String query, ActionFilter filter) {
        if (record == null) {
            return false;
        }
        ActionFilter effectiveFilter = filter == null ? ActionFilter.NONE : filter;
        if (!effectiveFilter.matches(record)) {
            return false;
        }
        if (query == null || query.isBlank()) {
            return true;
        }
        String needle = query.trim().toLowerCase(Locale.ROOT);
        if (record.label().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        if (record.actionType().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        String payloadText = searchablePayloadText(record).toLowerCase(Locale.ROOT);
        return payloadText.contains(needle);
    }

    private static String searchablePayloadText(MenuItemRecord record) {
        return switch (record.actionType()) {
            case BuiltinActionIds.ITEM_USE -> record.payload().getString("item").orElse("")
                + " " + record.payload().getString("itemMode").orElse("");
            case BuiltinActionIds.KEYBIND -> record.payload().getString("key").orElse("");
            case BuiltinActionIds.COMMAND -> record.payload().getString("command").orElse("");
            case BuiltinActionIds.CATEGORY -> record.payload().getString("category").orElse("");
            default -> "";
        };
    }

    private void markEdited() {
        if (activeContext.scope() != ProfileScope.GLOBAL) {
            editedInScopedContext = true;
            activeProfileName = ProfileStore.LOCAL_CUSTOM_PROFILE_NAME;
        }
    }

    private void refreshProfileList() {
        cachedProfiles = profileStore.listNamedProfiles();
    }

    private boolean isInSubcategory() {
        return !CategoryCatalog.ROOT_CATEGORY.equals(selectedCategory);
    }

    private List<IndexedRecord> filteredEntries() {
        List<MenuItemRecord> all = draftCatalog.entriesIn(selectedCategory);
        List<IndexedRecord> result = new ArrayList<>(all.size());
        for (int index = 0; index < all.size(); index++) {
            MenuItemRecord record = all.get(index);
            if (matchesSearchAndFilter(record, searchQuery, activeFilter)) {
                result.add(new IndexedRecord(index, record));
            }
        }
        return result;
    }

    @Override
    protected void init() {
        clearWidgets();
        rowButtons.clear();
        refreshProfileList();
        if (isInSubcategory() && !draftCatalog.hasCategory(selectedCategory)) {
            selectedCategory = CategoryCatalog.ROOT_CATEGORY;
            categoryHistory.clear();
        }

        modalW = Math.min(548, width - 20);
        modalH = Math.min(356, height - 20);
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        innerX = modalX + 12;
        innerW = modalW - 24;
        int gap = 6;

        profileBtnW = Math.min(206, Math.max(142, modalW / 3));
        profileBtnX = modalX + modalW - profileBtnW - 10;
        profileBtnY = modalY + 5;

        addRenderableWidget(Button.builder(
            Component.empty(),
            button -> {
                refreshProfileList();
                profileDropdownOpen = !profileDropdownOpen;
                dropdownScrollOffset = 0;
            }
        ).bounds(profileBtnX, profileBtnY, profileBtnW, 20).build());

        int toolbarY = modalY + HEADER_HEIGHT + 8;
        int filterBtnW = 132;
        int searchW = Math.max(110, innerW - filterBtnW - gap);

        searchBox = new EditBox(font, innerX, toolbarY, searchW, 20, Component.translatable("cfm.editor.search"));
        searchBox.setMaxLength(MAX_SEARCH_LENGTH);
        searchBox.setValue(searchQuery);
        searchBox.setHint(Component.translatable("cfm.editor.search"));
        searchBox.setResponder(value -> {
            searchQuery = value == null ? "" : value;
            scrollOffset = 0;
            rebuildEntryRowWidgets();
        });
        addRenderableWidget(searchBox);

        Button filterButton = Button.builder(
            filterButtonMessage(),
            button -> {
                profileDropdownOpen = false;
                activeFilter = activeFilter.next();
                button.setMessage(filterButtonMessage());
                scrollOffset = 0;
                rebuildEntryRowWidgets();
            }
        ).bounds(innerX + searchW + gap, toolbarY, filterBtnW, 20).build();
        addRenderableWidget(filterButton);

        breadcrumbY = toolbarY + 26;
        if (isInSubcategory()) {
            addRenderableWidget(Button.builder(
                Component.translatable("cfm.editor.back"),
                button -> navigateBack()
            ).bounds(innerX, breadcrumbY, 62, 20).build());
            listTop = breadcrumbY + 26;
        } else {
            listTop = toolbarY + 28;
        }

        listBottom = Math.max(listTop + ROW_HEIGHT, modalY + modalH - 52);

        int footerY = modalY + modalH - 28;
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.add_action"), button -> addEntry())
            .bounds(innerX, footerY, 114, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.cancel"), button -> onClose())
            .bounds(innerX + innerW - 210, footerY, 92, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("cfm.editor.save"), button -> saveAndClose())
            .bounds(innerX + innerW - 112, footerY, 112, 20).build());

        rebuildEntryRowWidgets();
    }

    private Component filterButtonMessage() {
        return Component.translatable(
            "cfm.editor.filter_button",
            Component.translatable(activeFilter.labelKey())
        );
    }

    private void rebuildEntryRowWidgets() {
        for (Button button : rowButtons) {
            removeWidget(button);
        }
        rowButtons.clear();

        List<IndexedRecord> visibleEntries = filteredEntries();
        int totalInCategory = draftCatalog.entriesIn(selectedCategory).size();
        boolean filteringActive = !searchQuery.isBlank() || activeFilter != ActionFilter.NONE;
        int visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        int maxOffset = Math.max(0, visibleEntries.size() - visibleRows);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxOffset));

        for (int row = 0; row < visibleRows; row++) {
            int filteredIdx = scrollOffset + row;
            if (filteredIdx >= visibleEntries.size()) {
                break;
            }
            IndexedRecord indexed = visibleEntries.get(filteredIdx);
            int actualIndex = indexed.actualIndex();
            int rowY = listTop + row * ROW_HEIGHT + 4;
            int actionsRight = innerX + innerW - 10;

            Button deleteButton = Button.builder(Component.literal("✕"), button -> deleteEntry(actualIndex))
                .bounds(actionsRight - 22, rowY, 22, 20).build();
            addRenderableWidget(deleteButton);
            rowButtons.add(deleteButton);

            Button downButton = Button.builder(Component.literal("▼"), button -> moveEntry(actualIndex, 1))
                .bounds(actionsRight - 46, rowY, 22, 20).build();
            downButton.active = !filteringActive && actualIndex < totalInCategory - 1;
            addRenderableWidget(downButton);
            rowButtons.add(downButton);

            Button upButton = Button.builder(Component.literal("▲"), button -> moveEntry(actualIndex, -1))
                .bounds(actionsRight - 70, rowY, 22, 20).build();
            upButton.active = !filteringActive && actualIndex > 0;
            addRenderableWidget(upButton);
            rowButtons.add(upButton);

            Button editButton = Button.builder(Component.translatable("cfm.editor.edit"), button -> editEntry(actualIndex))
                .bounds(actionsRight - 118, rowY, 44, 20).build();
            addRenderableWidget(editButton);
            rowButtons.add(editButton);
        }
    }

    private void enterCategory(String targetCategory) {
        if (targetCategory == null || targetCategory.isBlank() || targetCategory.equals(selectedCategory)) {
            return;
        }
        if (!draftCatalog.hasCategory(targetCategory)) {
            draftCatalog = draftCatalog.withCategory(targetCategory, List.of());
        }
        categoryHistory.push(selectedCategory);
        selectedCategory = targetCategory;
        searchQuery = "";
        activeFilter = ActionFilter.NONE;
        scrollOffset = 0;
        profileDropdownOpen = false;
        setStatus("", false);
        init();
    }

    private void navigateBack() {
        if (!isInSubcategory()) {
            return;
        }
        String parent = categoryHistory.isEmpty() ? CategoryCatalog.ROOT_CATEGORY : categoryHistory.pop();
        if (!draftCatalog.hasCategory(parent)) {
            parent = CategoryCatalog.ROOT_CATEGORY;
            categoryHistory.clear();
        }
        selectedCategory = parent;
        searchQuery = "";
        activeFilter = ActionFilter.NONE;
        scrollOffset = 0;
        profileDropdownOpen = false;
        setStatus("", false);
        init();
    }

    private void loadNamedProfile(ProfileStore.NamedProfile profile) {
        String traceId = TraceIds.newTraceId();
        try {
            draftCatalog = profileStore.loadNamedProfile(profile.displayName());
            activeProfileName = profile.displayName();
            editedInScopedContext = false;
            selectedCategory = CategoryCatalog.ROOT_CATEGORY;
            categoryHistory.clear();
            searchQuery = "";
            activeFilter = ActionFilter.NONE;
            scrollOffset = 0;
            setStatus(Component.translatable("cfm.editor.status_profile_loaded", activeProfileName).getString(), false);
            init();
        } catch (IOException | RuntimeException exception) {
            CfmLog.LOGGER.error(
                "event=editor.profile.load_failed trace_id={} module=editor class=CfmEditorScreen method=loadNamedProfile error_code=CFM_PROFILE_LOAD_FAILED outcome=failure",
                traceId,
                exception
            );
            setStatus(CfmNotice.format("CFM_PROFILE_LOAD_FAILED", traceId).message().getString(), true);
        }
    }

    private void deleteNamedProfile(ProfileStore.NamedProfile profile) {
        if (profile.isDefault()) {
            return;
        }
        String traceId = TraceIds.newTraceId();
        try {
            profileStore.deleteNamedProfile(profile.displayName(), traceId);
            if (profile.displayName().equalsIgnoreCase(activeProfileName)) {
                activeProfileName = activeContext.scope() == ProfileScope.GLOBAL
                    ? ProfileStore.DEFAULT_PROFILE_NAME
                    : ProfileStore.LOCAL_CUSTOM_PROFILE_NAME;
                editedInScopedContext = activeContext.scope() != ProfileScope.GLOBAL;
            }
            refreshProfileList();
            setStatus(Component.translatable("cfm.editor.status_profile_deleted", profile.displayName()).getString(), false);
        } catch (IOException | RuntimeException exception) {
            CfmLog.LOGGER.error(
                "event=editor.profile.delete_failed trace_id={} module=editor class=CfmEditorScreen method=deleteNamedProfile error_code=CFM_PROFILE_DELETE_FAILED outcome=failure",
                traceId,
                exception
            );
            setStatus(CfmNotice.format("CFM_PROFILE_DELETE_FAILED", traceId).message().getString(), true);
        }
    }

    private ActionEditScreen.CategoryController createDraftCategoryController() {
        return new ActionEditScreen.CategoryController() {
            @Override
            public List<String> customCategories() {
                return draftCatalog.customCategoryNames();
            }

            @Override
            public int entryCount(String category) {
                return draftCatalog.entriesIn(category).size();
            }

            @Override
            public boolean existsIgnoreCase(String name) {
                return draftCatalog.hasCategoryIgnoreCase(name);
            }

            @Override
            public void onCreateCategory(String name, String iconId) {
                draftCatalog = draftCatalog.withCreatedCategory(name, iconId);
                markEdited();
            }

            @Override
            public void onDeleteCategory(String name) {
                draftCatalog = draftCatalog.withDeletedCategoryCascade(name);
                markEdited();
                if (name.equals(selectedCategory)) {
                    selectedCategory = CategoryCatalog.ROOT_CATEGORY;
                    categoryHistory.clear();
                    scrollOffset = 0;
                }
            }
        };
    }

    private void addEntry() {
        if (minecraft == null) {
            return;
        }
        profileDropdownOpen = false;
        String originCategory = selectedCategory;
        minecraft.setScreen(new ActionEditScreen(
            this,
            registry,
            createDraftCategoryController(),
            originCategory,
            null,
            (targetCategory, record) -> {
                draftCatalog = draftCatalog.withAppliedAction(originCategory, -1, null, targetCategory, record);
                markEdited();
                if (!targetCategory.equals(selectedCategory)) {
                    selectedCategory = targetCategory;
                }
                setStatus("", false);
            }
        ));
    }

    private void editEntry(int index) {
        if (minecraft == null) {
            return;
        }
        profileDropdownOpen = false;
        String originCategory = selectedCategory;
        List<MenuItemRecord> current = draftCatalog.entriesIn(originCategory);
        if (index < 0 || index >= current.size()) {
            return;
        }
        MenuItemRecord originalRecord = current.get(index);
        minecraft.setScreen(new ActionEditScreen(
            this,
            registry,
            createDraftCategoryController(),
            originCategory,
            originalRecord,
            (targetCategory, updatedRecord) -> {
                draftCatalog = draftCatalog.withAppliedAction(originCategory, index, originalRecord, targetCategory, updatedRecord);
                markEdited();
                if (!targetCategory.equals(selectedCategory)) {
                    selectedCategory = targetCategory;
                }
                setStatus("", false);
            },
            () -> {
                draftCatalog = draftCatalog.withRemovedAction(originCategory, index, originalRecord);
                markEdited();
                if (!draftCatalog.hasCategory(selectedCategory)) {
                    selectedCategory = CategoryCatalog.ROOT_CATEGORY;
                    categoryHistory.clear();
                    scrollOffset = 0;
                }
                setStatus("", false);
            }
        ));
    }

    private void deleteEntry(int index) {
        List<MenuItemRecord> current = draftCatalog.entriesIn(selectedCategory);
        if (index < 0 || index >= current.size()) {
            return;
        }
        MenuItemRecord original = current.get(index);
        draftCatalog = draftCatalog.withRemovedAction(selectedCategory, index, original);
        markEdited();
        if (!draftCatalog.hasCategory(selectedCategory)) {
            selectedCategory = CategoryCatalog.ROOT_CATEGORY;
            categoryHistory.clear();
            scrollOffset = 0;
            init();
            return;
        }
        rebuildEntryRowWidgets();
    }

    private void moveEntry(int index, int delta) {
        List<MenuItemRecord> next = new ArrayList<>(draftCatalog.entriesIn(selectedCategory));
        int target = index + delta;
        if (index < 0 || index >= next.size() || target < 0 || target >= next.size()) {
            return;
        }
        MenuItemRecord item = next.remove(index);
        next.add(target, item);
        draftCatalog = draftCatalog.withCategory(selectedCategory, next);
        markEdited();
        rebuildEntryRowWidgets();
    }

    private void saveAndClose() {
        String traceId = TraceIds.newTraceId();
        try {
            ProfileStore.LoadedContextProfile saved;
            if (activeContext.scope() != ProfileScope.GLOBAL
                && !editedInScopedContext
                && ProfileStore.DEFAULT_PROFILE_NAME.equalsIgnoreCase(activeProfileName)) {
                saved = profileStore.resetContextToDefault(activeContext, traceId);
            } else {
                String sourceToPersist = activeContext.scope() != ProfileScope.GLOBAL && editedInScopedContext
                    ? ProfileStore.LOCAL_CUSTOM_PROFILE_NAME
                    : activeProfileName;
                saved = profileStore.saveContextCatalog(
                    activeContext,
                    sourceToPersist,
                    draftCatalog,
                    traceId
                );
            }
            activeProfileName = saved.sourceProfileName();
            onSavedCallback.accept(activeProfileName);
            onClose();
        } catch (IOException | RuntimeException exception) {
            CfmLog.LOGGER.error(
                "event=editor.save.failed trace_id={} module=editor class=CfmEditorScreen method=saveAndClose error_code=CFM_SAVE_FAILED outcome=failure",
                traceId,
                exception
            );
            setStatus(CfmNotice.format("CFM_SAVE_FAILED", traceId).message().getString(), true);
        }
    }

    private void setStatus(String message, boolean error) {
        this.statusBanner = message == null ? "" : message;
        this.statusIsError = error;
    }

    private DropdownGeometry profileDropdownGeometry() {
        int visibleRows = Math.min(MAX_VISIBLE_DROPDOWN_PROFILES, cachedProfiles.size());
        int totalH = 2 + Math.max(1, visibleRows) * DROPDOWN_ROW_HEIGHT + 2;
        return new DropdownGeometry(profileBtnX, profileBtnY + 21, profileBtnW, totalH, visibleRows);
    }

    private boolean isPointInRect(double x, double y, int rx, int ry, int rw, int rh) {
        return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (profileDropdownOpen && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            profileDropdownOpen = false;
            return true;
        }
        if (isInSubcategory()
            && (searchBox == null || !searchBox.isFocused())
            && event.key() == GLFW.GLFW_KEY_BACKSPACE) {
            navigateBack();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (profileDropdownOpen) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (isPointInRect(event.x(), event.y(), profileBtnX, profileBtnY, profileBtnW, 20)) {
                    profileDropdownOpen = false;
                    return true;
                }
                if (handleProfileDropdownClick(event.x(), event.y())) {
                    return true;
                }
            }
            profileDropdownOpen = false;
            return true;
        }

        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
            && isInSubcategory()
            && isPointInRect(event.x(), event.y(), innerX, listTop, innerW, listBottom - listTop)) {
            navigateBack();
            return true;
        }

        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
            && handleCategoryRowClick(event.x(), event.y())) {
            return true;
        }

        return super.mouseClicked(event, isDoubleClick);
    }

    private boolean handleCategoryRowClick(double mouseX, double mouseY) {
        int actionsRight = innerX + innerW - 10;
        int clickableLeft = innerX + 3;
        int clickableRight = actionsRight - 122;
        if (mouseX < clickableLeft || mouseX >= clickableRight || mouseY < listTop || mouseY >= listBottom) {
            return false;
        }
        List<IndexedRecord> entries = filteredEntries();
        int visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        for (int row = 0; row < visibleRows; row++) {
            int idx = scrollOffset + row;
            if (idx >= entries.size()) {
                break;
            }
            int rowY = listTop + row * ROW_HEIGHT;
            if (mouseY >= rowY + 2 && mouseY < rowY + ROW_HEIGHT - 1) {
                MenuItemRecord record = entries.get(idx).record();
                if (BuiltinActionIds.CATEGORY.equals(record.actionType())) {
                    String targetCategory = record.payload().getString("category").orElse("");
                    if (!targetCategory.isBlank()) {
                        enterCategory(targetCategory);
                        return true;
                    }
                }
                return false;
            }
        }
        return false;
    }

    private boolean handleProfileDropdownClick(double mouseX, double mouseY) {
        DropdownGeometry geom = profileDropdownGeometry();
        if (!isPointInRect(mouseX, mouseY, geom.x(), geom.y(), geom.width(), geom.height())) {
            return false;
        }
        int maxOffset = Math.max(0, cachedProfiles.size() - geom.visibleRows());
        dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset, maxOffset));

        int listStartY = geom.y() + 2;
        for (int row = 0; row < geom.visibleRows(); row++) {
            int rowY = listStartY + row * DROPDOWN_ROW_HEIGHT;
            if (mouseY >= rowY && mouseY < rowY + DROPDOWN_ROW_HEIGHT) {
                ProfileStore.NamedProfile profile = cachedProfiles.get(dropdownScrollOffset + row);
                int delX = geom.x() + geom.width() - DROPDOWN_DELETE_SIZE - 4;
                int delY = rowY + (DROPDOWN_ROW_HEIGHT - DROPDOWN_DELETE_SIZE) / 2;
                if (!profile.isDefault() && isPointInRect(mouseX, mouseY, delX, delY, DROPDOWN_DELETE_SIZE, DROPDOWN_DELETE_SIZE)) {
                    deleteNamedProfile(profile);
                    return true;
                }
                profileDropdownOpen = false;
                loadNamedProfile(profile);
                return true;
            }
        }
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);

        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + HEADER_HEIGHT, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + HEADER_HEIGHT, modalX + modalW - 1, modalY + HEADER_HEIGHT + 1, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + HEADER_HEIGHT, CfmTheme.ACCENT_CYAN);

        CfmTheme.drawPanel(guiGraphics, innerX, listTop, innerW, listBottom - listTop, CfmTheme.PANEL_INNER_BG, CfmTheme.BORDER_SUBTLE);

        List<IndexedRecord> entries = filteredEntries();
        int visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        int actionsRight = innerX + innerW - 10;
        for (int row = 0; row < visibleRows; row++) {
            int index = scrollOffset + row;
            if (index >= entries.size()) {
                break;
            }
            MenuItemRecord record = entries.get(index).record();
            boolean isCategory = BuiltinActionIds.CATEGORY.equals(record.actionType());
            int rowY = listTop + row * ROW_HEIGHT;
            boolean hovered = !profileDropdownOpen
                && mouseX >= innerX + 2 && mouseX < innerX + innerW - 8
                && mouseY >= rowY + 1 && mouseY < rowY + ROW_HEIGHT - 1;
            boolean categoryBodyHovered = isCategory
                && !profileDropdownOpen
                && mouseX >= innerX + 3 && mouseX < actionsRight - 122
                && mouseY >= rowY + 2 && mouseY < rowY + ROW_HEIGHT - 1;
            int rowFill = hovered ? CfmTheme.SURFACE_HOVER : (row % 2 == 0 ? CfmTheme.SURFACE_BG : 0xB8121B28);
            int rowBorder = categoryBodyHovered
                ? CfmTheme.ACCENT_AMBER
                : (hovered ? CfmTheme.BORDER_STRONG : CfmTheme.BORDER_SUBTLE);
            CfmTheme.drawPanel(guiGraphics, innerX + 3, rowY + 2, innerW - 10, ROW_HEIGHT - 3, rowFill, rowBorder);
        }

        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + modalH - 35, modalX + modalW - 1, modalY + modalH - 34, CfmTheme.BORDER_SUBTLE);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int badgeW = CfmTheme.drawBadge(guiGraphics, font, "CFM", modalX + 12, modalY + 9, 0xCC112A3A, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
        guiGraphics.drawString(font, title, modalX + 18 + badgeW, modalY + 11, CfmTheme.TEXT_PRIMARY, true);

        renderProfileDropdownButton(guiGraphics);

        List<MenuItemRecord> allInCategory = draftCatalog.entriesIn(selectedCategory);
        List<IndexedRecord> entries = filteredEntries();

        if (isInSubcategory()) {
            String breadcrumb = buildBreadcrumb(entries.size(), allInCategory.size());
            int textX = innerX + 70;
            int maxW = Math.max(40, innerX + innerW - textX);
            String clipped = font.plainSubstrByWidth(breadcrumb, maxW);
            guiGraphics.drawString(font, clipped, textX, breadcrumbY + 6, CfmTheme.ACCENT_AMBER, true);
        }

        if (entries.isEmpty()) {
            String emptyKey = allInCategory.isEmpty() ? "cfm.editor.empty_category" : "cfm.editor.no_matches";
            guiGraphics.drawCenteredString(
                font,
                Component.translatable(emptyKey),
                width / 2,
                listTop + (listBottom - listTop) / 2 - 4,
                CfmTheme.TEXT_MUTED
            );
        } else {
            int visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
            int actionsRight = innerX + innerW - 10;
            for (int row = 0; row < visibleRows; row++) {
                int index = scrollOffset + row;
                if (index >= entries.size()) {
                    break;
                }
                MenuItemRecord record = entries.get(index).record();
                boolean isCategory = BuiltinActionIds.CATEGORY.equals(record.actionType());
                int rowY = listTop + row * ROW_HEIGHT;

                int iconBoxX = innerX + 8;
                int iconBoxY = rowY + 4;
                CfmTheme.drawPanel(guiGraphics, iconBoxX, iconBoxY, 20, 20, CfmTheme.ICON_WELL_BG, CfmTheme.BORDER_SUBTLE);

                String itemId = record.payload().getString("item").orElse("");
                String iconId = record.icon().isBlank() && BuiltinActionIds.ITEM_USE.equals(record.actionType())
                    ? itemId
                    : record.icon();
                String explicitIconData = record.payload().getString("iconData").orElse("");
                String iconData = !explicitIconData.isBlank()
                    ? explicitIconData
                    : (BuiltinActionIds.ITEM_USE.equals(record.actionType()) && iconId.equals(itemId)
                        ? record.payload().getString("itemData").orElse("")
                        : "");
                ItemStack iconStack = ItemStackSnapshot.resolveDisplayStack(iconId, iconData);
                if (!iconStack.isEmpty()) {
                    guiGraphics.renderFakeItem(iconStack, iconBoxX + 2, iconBoxY + 2);
                } else {
                    String glyph = record.label().substring(0, 1).toUpperCase(Locale.ROOT);
                    guiGraphics.drawString(font, glyph, iconBoxX + (20 - font.width(glyph)) / 2, iconBoxY + 6, CfmTheme.actionTypeAccent(record.actionType()), false);
                }

                boolean missingProvider = !isCategory
                    && !BuiltinActionIds.ITEM_USE.equals(record.actionType())
                    && registry.find(record.actionType()).isEmpty();

                String tag = missingProvider ? "MISSING" : CfmTheme.actionTypeTag(record.actionType());
                int tagAccent = missingProvider ? CfmTheme.ACCENT_RED : CfmTheme.actionTypeAccent(record.actionType());
                int tagX = iconBoxX + 26;
                int tagW = CfmTheme.drawBadge(guiGraphics, font, tag, tagX, rowY + 7, 0xCC0D1824, CfmTheme.withAlpha(tagAccent, 0.7f), tagAccent);

                int textX = tagX + tagW + 7;
                int rightLimit = actionsRight - (isCategory ? 136 : 124);
                int maxTextW = Math.max(30, rightLimit - textX);
                String summary = summarizeRecord(record);
                String fullLabel = summary.isBlank() ? record.label() : record.label() + "  ·  " + summary;
                String clipped = font.plainSubstrByWidth(fullLabel, maxTextW);
                guiGraphics.drawString(font, clipped, textX, rowY + 10, missingProvider ? CfmTheme.TEXT_ERROR : CfmTheme.TEXT_PRIMARY, true);

                if (isCategory) {
                    boolean bodyHovered = !profileDropdownOpen
                        && mouseX >= innerX + 3 && mouseX < actionsRight - 122
                        && mouseY >= rowY + 2 && mouseY < rowY + ROW_HEIGHT - 1;
                    guiGraphics.drawString(
                        font,
                        "›",
                        actionsRight - 130,
                        rowY + 10,
                        bodyHovered ? CfmTheme.ACCENT_AMBER : CfmTheme.TEXT_MUTED,
                        true
                    );
                }
            }
            CfmTheme.drawScrollbar(guiGraphics, innerX + innerW - 5, listTop + 3, listBottom - 3, entries.size(), visibleRows, scrollOffset);
        }

        if (!statusBanner.isBlank()) {
            String clippedStatus = font.plainSubstrByWidth(statusBanner, innerW - 12);
            guiGraphics.drawCenteredString(font, Component.literal(clippedStatus), width / 2, modalY + modalH - 47, statusIsError ? CfmTheme.TEXT_ERROR : CfmTheme.TEXT_SUCCESS);
        }

        if (profileDropdownOpen) {
            renderProfileDropdown(guiGraphics, mouseX, mouseY);
        }
    }

    private String buildBreadcrumb(int shownCount, int totalCount) {
        List<String> chain = new ArrayList<>();
        if (categoryHistory.isEmpty()) {
            chain.add(CategoryCatalog.ROOT_CATEGORY);
        } else {
            List<String> history = new ArrayList<>(categoryHistory);
            for (int i = history.size() - 1; i >= 0; i--) {
                chain.add(history.get(i));
            }
        }
        chain.add(selectedCategory);
        String countPart = shownCount == totalCount
            ? " (" + totalCount + ")"
            : " (" + shownCount + "/" + totalCount + ")";
        return String.join(" › ", chain) + countPart;
    }

    private void renderProfileDropdownButton(GuiGraphics guiGraphics) {
        String prefix = Component.translatable("cfm.editor.profile_dropdown_prefix").getString();
        String arrow = profileDropdownOpen ? " ▴" : " ▾";
        int textY = profileBtnY + (20 - font.lineHeight) / 2;

        int prefixX = profileBtnX + 6;
        int arrowW = font.width(arrow);
        int arrowX = profileBtnX + profileBtnW - 6 - arrowW;
        int nameX = prefixX + font.width(prefix);
        int nameMaxW = Math.max(16, arrowX - nameX);

        boolean localCustom = activeContext.scope() != ProfileScope.GLOBAL
            && ProfileStore.isLocalCustomProfile(activeProfileName);
        int nameColor = localCustom ? CfmTheme.ACCENT_AMBER : CfmTheme.ACCENT_CYAN;

        guiGraphics.drawString(font, prefix, prefixX, textY, CfmTheme.TEXT_PRIMARY, true);
        CfmTheme.drawMarqueeText(guiGraphics, font, activeProfileName, nameX, textY, nameMaxW, nameColor, true);
        guiGraphics.drawString(font, arrow, arrowX, textY, CfmTheme.TEXT_PRIMARY, true);
    }

    private void renderProfileDropdown(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        DropdownGeometry geom = profileDropdownGeometry();
        int maxOffset = Math.max(0, cachedProfiles.size() - geom.visibleRows());
        dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset, maxOffset));

        guiGraphics.fill(RenderPipelines.GUI, geom.x() - 2, geom.y() - 2, geom.x() + geom.width() + 2, geom.y() + geom.height() + 2, 0x70000000);
        CfmTheme.drawPanel(guiGraphics, geom.x(), geom.y(), geom.width(), geom.height(), 0xFF0C131D, CfmTheme.BORDER_FOCUSED);

        int listStartY = geom.y() + 2;
        for (int row = 0; row < geom.visibleRows(); row++) {
            ProfileStore.NamedProfile profile = cachedProfiles.get(dropdownScrollOffset + row);
            int rowY = listStartY + row * DROPDOWN_ROW_HEIGHT;
            boolean selected = !editedInScopedContext && profile.displayName().equalsIgnoreCase(activeProfileName);
            boolean showDelete = !profile.isDefault();

            int delX = geom.x() + geom.width() - DROPDOWN_DELETE_SIZE - 4;
            int delY = rowY + (DROPDOWN_ROW_HEIGHT - DROPDOWN_DELETE_SIZE) / 2;
            boolean delHovered = showDelete && isPointInRect(mouseX, mouseY, delX, delY, DROPDOWN_DELETE_SIZE, DROPDOWN_DELETE_SIZE);
            boolean rowHovered = isPointInRect(mouseX, mouseY, geom.x() + 2, rowY, geom.width() - 4, DROPDOWN_ROW_HEIGHT);

            if (selected || rowHovered) {
                int bg = rowHovered && !delHovered ? CfmTheme.SURFACE_HOVER : (selected ? 0xCC122234 : 0x00000000);
                if (bg != 0) {
                    guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, rowY, geom.x() + geom.width() - 2, rowY + DROPDOWN_ROW_HEIGHT, bg);
                }
            }
            if (selected) {
                guiGraphics.fill(RenderPipelines.GUI, geom.x() + 2, rowY + 2, geom.x() + 4, rowY + DROPDOWN_ROW_HEIGHT - 2, CfmTheme.ACCENT_CYAN);
            }

            String countText = "(" + profile.entryCount() + ")";
            int countW = font.width(countText);
            int rightAnchor = showDelete ? delX - 5 : geom.x() + geom.width() - 7;
            int nameX = geom.x() + 9;
            int maxNameW = Math.max(16, (rightAnchor - countW - 6) - nameX);

            CfmTheme.drawMarqueeText(
                guiGraphics,
                font,
                profile.displayName(),
                nameX,
                rowY + 6,
                maxNameW,
                selected ? CfmTheme.ACCENT_CYAN : CfmTheme.TEXT_PRIMARY,
                false
            );
            guiGraphics.drawString(font, countText, rightAnchor - countW, rowY + 6, CfmTheme.TEXT_MUTED, false);

            if (showDelete) {
                int delFill = delHovered ? 0xDD4C161D : 0xAA161F2D;
                int delBorder = delHovered ? CfmTheme.ACCENT_RED : CfmTheme.BORDER_SUBTLE;
                int delText = delHovered ? CfmTheme.ACCENT_RED : CfmTheme.TEXT_MUTED;
                CfmTheme.drawPanel(guiGraphics, delX, delY, DROPDOWN_DELETE_SIZE, DROPDOWN_DELETE_SIZE, delFill, delBorder);
                int xGlyphX = delX + (DROPDOWN_DELETE_SIZE - font.width("✕")) / 2;
                int xGlyphY = delY + (DROPDOWN_DELETE_SIZE - font.lineHeight) / 2;
                guiGraphics.drawString(font, "✕", xGlyphX, xGlyphY, delText, false);
            }
        }
    }

    private static String summarizeRecord(MenuItemRecord record) {
        return switch (record.actionType()) {
            case BuiltinActionIds.ITEM_USE -> {
                String item = record.payload().getString("item").orElse("");
                ItemUseMode mode = ItemUseMode.fromId(record.payload().getString("itemMode").orElse(""));
                String modeLabel = Component.translatable(mode.labelKey()).getString();
                yield mode == ItemUseMode.DEFAULT ? item : item + " [" + modeLabel + "]";
            }
            case BuiltinActionIds.KEYBIND -> record.payload().getString("key").orElse("");
            case BuiltinActionIds.COMMAND -> record.payload().getString("command").orElse("");
            case BuiltinActionIds.CATEGORY -> "› " + record.payload().getString("category").orElse("");
            default -> record.actionType();
        };
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (profileDropdownOpen) {
            int maxOffset = Math.max(0, cachedProfiles.size() - MAX_VISIBLE_DROPDOWN_PROFILES);
            if (maxOffset > 0) {
                int delta = verticalAmount > 0 ? -1 : 1;
                dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset + delta, maxOffset));
            }
            return true;
        }
        List<IndexedRecord> entries = filteredEntries();
        int visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        int maxOffset = Math.max(0, entries.size() - visibleRows);
        int delta = verticalAmount > 0 ? -1 : 1;
        int nextOffset = Math.max(0, Math.min(scrollOffset + delta, maxOffset));
        if (nextOffset != scrollOffset) {
            scrollOffset = nextOffset;
            rebuildEntryRowWidgets();
        }
        return true;
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parentScreen);
        }
    }

    private record IndexedRecord(int actualIndex, MenuItemRecord record) {
    }

    private record DropdownGeometry(int x, int y, int width, int height, int visibleRows) {
    }
}
