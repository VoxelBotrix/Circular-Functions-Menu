package dev.voxelbotrix.cfm.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.voxelbotrix.cfm.action.ActionDispatchResult;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.action.builtin.ItemUseAction;
import dev.voxelbotrix.cfm.action.builtin.KeybindDriver;
import dev.voxelbotrix.cfm.api.CfmActionApi;
import dev.voxelbotrix.cfm.config.ActionCatalogLoader;
import dev.voxelbotrix.cfm.config.CategoryCatalog;
import dev.voxelbotrix.cfm.config.CfmSettings;
import dev.voxelbotrix.cfm.config.MenuItemRecord;
import dev.voxelbotrix.cfm.config.ProfileContext;
import dev.voxelbotrix.cfm.config.ProfileScope;
import dev.voxelbotrix.cfm.config.ProfileStore;
import dev.voxelbotrix.cfm.editor.ActionEditScreen;
import dev.voxelbotrix.cfm.editor.CfmEditorScreen;
import dev.voxelbotrix.cfm.editor.CfmSettingsScreenFactory;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import dev.voxelbotrix.cfm.menu.CfmMenuOverlay;
import dev.voxelbotrix.cfm.menu.CfmNotice;
import dev.voxelbotrix.cfm.menu.CfmRadialMenuScreen;
import dev.voxelbotrix.cfm.menu.KeyEdgeState;
import dev.voxelbotrix.cfm.menu.MenuActivationState;
import dev.voxelbotrix.cfm.menu.MenuEntry;
import dev.voxelbotrix.cfm.menu.MenuLayout;
import dev.voxelbotrix.cfm.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;

public final class CfmClient {
    private static final KeyMapping.Category CFM_KEY_CATEGORY = KeyMapping.Category.register(
        Identifier.fromNamespaceAndPath("cfm", "menu")
    );
    private static final KeyMapping OPEN_MENU = new KeyMapping(
        "key.cfm.open_menu", GLFW.GLFW_KEY_R, CFM_KEY_CATEGORY
    );
    private static final KeyMapping EDIT_MODIFIER = new KeyMapping(
        "key.cfm.edit_modifier", GLFW.GLFW_KEY_LEFT_SHIFT, CFM_KEY_CATEGORY
    );
    private static final KeyMapping SWITCH_SIDE = new KeyMapping(
        "key.cfm.switch_side", GLFW.GLFW_KEY_UNKNOWN, CFM_KEY_CATEGORY
    );
    private static final KeyMapping OPEN_EDITOR = new KeyMapping(
        "key.cfm.open_editor", GLFW.GLFW_KEY_UNKNOWN, CFM_KEY_CATEGORY
    );

    private static final KeybindDriver KEYBIND_DRIVER = new KeybindDriver();
    private static final MenuActivationState ACTIVATION = new MenuActivationState();
    private static final KeyEdgeState MENU_KEY_EDGE = new KeyEdgeState();
    private static final CfmMenuOverlay MENU_OVERLAY = new CfmMenuOverlay();
    private static final ActionCatalogLoader CATALOG_LOADER = new ActionCatalogLoader(CfmActionApi.registry());

    private static ProfileStore profileStore;
    private static volatile CfmSettings settings = CfmSettings.DEFAULT;
    private static volatile ProfileContext activeContext = ProfileContext.global();
    private static boolean suppressingModHudLayers;
    private static volatile CompletableFuture<ProfileStore.LoadedContextProfile> activeProfileFuture =
        CompletableFuture.completedFuture(new ProfileStore.LoadedContextProfile(
            ProfileContext.global(),
            ProfileStore.DEFAULT_PROFILE_NAME,
            CategoryCatalog.empty(),
            false
        ));

    private CfmClient() {
    }

    public static void initialize(Path configRoot) {
        String traceId = TraceIds.newTraceId();
        profileStore = new ProfileStore(configRoot.resolve("cfm"), CATALOG_LOADER);
        BuiltinActionProviders.registerAll(CfmActionApi.registry(), KEYBIND_DRIVER);
        settings = profileStore.loadSettings();
        activeContext = ProfileContext.global();
        reloadContextAsync(activeContext);
        CfmLog.LOGGER.info(
            "event=client.initialize trace_id={} module=client class=CfmClient method=initialize status=success",
            traceId
        );
    }

    public static List<KeyMapping> keyMappings() {
        return List.of(OPEN_MENU, EDIT_MODIFIER, SWITCH_SIDE, OPEN_EDITOR);
    }

    public static Screen createSettingsScreen(Screen parent) {
        return CfmSettingsScreenFactory.create(
            parent,
            CfmClient::currentSettings,
            CfmClient::updateSettings,
            CfmClient::openEditorScreen,
            new CfmSettingsScreenFactory.Keybinds(
                openMenuKey(),
                editModifierKey(),
                switchSideKey(),
                openEditorKey()
            ),
            createProfileController()
        );
    }

    public static void onConnectionStateChanged(Minecraft minecraft) {
        syncContextIfChanged(minecraft);
    }

    public static KeyMapping openMenuKey() {
        return OPEN_MENU;
    }

    public static KeyMapping editModifierKey() {
        return EDIT_MODIFIER;
    }

    public static KeyMapping switchSideKey() {
        return SWITCH_SIDE;
    }

    public static KeyMapping openEditorKey() {
        return OPEN_EDITOR;
    }

    public static boolean shouldHideModHuds() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean radialOpen = minecraft != null && minecraft.screen instanceof CfmRadialMenuScreen;
        return (MENU_OVERLAY.isActive() || radialOpen) && settings.hideModHuds();
    }

    public static boolean isSuppressingModHudLayers() {
        return suppressingModHudLayers;
    }

    public static void setSuppressingModHudLayers(boolean suppressing) {
        suppressingModHudLayers = suppressing;
    }

    public static boolean isVanillaHudLayerNamespace(String namespace) {
        return "minecraft".equals(namespace);
    }

    public static void renderMenuOverlay(GuiGraphics guiGraphics, Minecraft minecraft) {
        MENU_OVERLAY.render(guiGraphics, minecraft);
    }

    public static CfmSettings currentSettings() {
        return settings;
    }

    public static void updateSettings(CfmSettings updatedSettings) {
        if (updatedSettings == null) {
            return;
        }
        String previousProfile = settings.activeProfile();
        CfmSettings normalized = activeContext.scope() == ProfileScope.GLOBAL
            ? updatedSettings
            : updatedSettings.withActiveProfile(previousProfile);
        settings = normalized;
        if (MENU_OVERLAY.isActive()) {
            MENU_OVERLAY.close("settings_updated");
        }
        ACTIVATION.reset();
        MENU_KEY_EDGE.reset();
        persistSettingsAsync(normalized);
        if (activeContext.scope() == ProfileScope.GLOBAL
            && !previousProfile.equalsIgnoreCase(normalized.activeProfile())) {
            reloadContextAsync(activeContext);
        }
    }

    public static void openEditorScreen(Screen parentScreen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }
        openEditor(minecraft, CategoryCatalog.ROOT_CATEGORY, parentScreen);
    }

    public static CfmSettingsScreenFactory.ProfileController createProfileController() {
        return new CfmSettingsScreenFactory.ProfileController() {
            @Override
            public String activeProfileName() {
                syncContextIfChanged(Minecraft.getInstance());
                ProfileStore.LoadedContextProfile current = activeProfileFuture.getNow(null);
                if (current != null && current.context().equals(activeContext)) {
                    return current.sourceProfileName();
                }
                if (profileStore != null) {
                    try {
                        return profileStore.loadContextCatalog(activeContext, settings.activeProfile()).sourceProfileName();
                    } catch (Exception exception) {
                        return settings.activeProfile();
                    }
                }
                return settings.activeProfile();
            }

            @Override
            public String activeContextLabel() {
                syncContextIfChanged(Minecraft.getInstance());
                return activeContext.scope() == ProfileScope.GLOBAL ? "" : activeContext.displayLabel();
            }

            @Override
            public int activeEntryCount() {
                if (profileStore == null) {
                    return 0;
                }
                syncContextIfChanged(Minecraft.getInstance());
                try {
                    return profileStore.loadContextCatalog(activeContext, settings.activeProfile()).catalog().totalEntryCount();
                } catch (Exception exception) {
                    return 0;
                }
            }

            @Override
            public List<ProfileStore.NamedProfile> listProfiles() {
                if (profileStore == null) {
                    return List.of(new ProfileStore.NamedProfile(
                        ProfileStore.DEFAULT_PROFILE_ID,
                        ProfileStore.DEFAULT_PROFILE_NAME,
                        0,
                        true
                    ));
                }
                return profileStore.listNamedProfiles();
            }

            @Override
            public void saveCurrentAs(String profileName) {
                if (profileStore == null || profileName == null || profileName.isBlank()) {
                    return;
                }
                Minecraft minecraft = Minecraft.getInstance();
                syncContextIfChanged(minecraft);
                String traceId = TraceIds.newTraceId();
                try {
                    ProfileContext context = activeContext;
                    CategoryCatalog currentCatalog = profileStore.loadContextCatalog(context, settings.activeProfile()).catalog();
                    ProfileStore.NamedProfile saved = profileStore.saveNamedProfile(profileName, currentCatalog, traceId);
                    if (context.scope() != ProfileScope.GLOBAL) {
                        if (saved.isDefault()) {
                            profileStore.resetContextToDefault(context, traceId);
                        } else {
                            profileStore.saveContextCatalog(context, saved.displayName(), currentCatalog, traceId);
                        }
                    } else {
                        settings = settings.withActiveProfile(saved.displayName());
                        persistSettingsAsync(settings);
                    }
                    reloadContextAsync(context);
                } catch (Exception exception) {
                    CfmLog.LOGGER.error(
                        "event=config.profile.ui_save_failed trace_id={} module=config class=CfmClient method=saveCurrentAs error_code=CFM_PROFILE_SAVE_FAILED outcome=failure",
                        traceId,
                        exception
                    );
                    notifyPlayer(minecraft, "CFM_PROFILE_SAVE_FAILED", traceId);
                }
            }

            @Override
            public void loadProfile(String profileName) {
                if (profileStore == null || profileName == null || profileName.isBlank()) {
                    return;
                }
                Minecraft minecraft = Minecraft.getInstance();
                syncContextIfChanged(minecraft);
                String traceId = TraceIds.newTraceId();
                try {
                    ProfileContext context = activeContext;
                    ProfileStore.LoadedContextProfile loaded = profileStore.applyNamedProfileToContext(context, profileName, traceId);
                    if (context.scope() == ProfileScope.GLOBAL) {
                        settings = settings.withActiveProfile(loaded.sourceProfileName());
                        persistSettingsAsync(settings);
                    }
                    reloadContextAsync(context);
                } catch (Exception exception) {
                    CfmLog.LOGGER.error(
                        "event=config.profile.ui_load_failed trace_id={} module=config class=CfmClient method=loadProfile error_code=CFM_PROFILE_LOAD_FAILED outcome=failure",
                        traceId,
                        exception
                    );
                    notifyPlayer(minecraft, "CFM_PROFILE_LOAD_FAILED", traceId);
                }
            }

            @Override
            public void deleteProfile(String profileName) {
                if (profileStore == null || profileName == null || profileName.isBlank()) {
                    return;
                }
                Minecraft minecraft = Minecraft.getInstance();
                syncContextIfChanged(minecraft);
                String traceId = TraceIds.newTraceId();
                try {
                    profileStore.deleteNamedProfile(profileName, traceId);
                    if (activeContext.scope() == ProfileScope.GLOBAL
                        && settings.activeProfile().equalsIgnoreCase(profileName.trim())) {
                        settings = settings.withActiveProfile(ProfileStore.DEFAULT_PROFILE_NAME);
                        persistSettingsAsync(settings);
                    }
                    reloadContextAsync(activeContext);
                } catch (Exception exception) {
                    CfmLog.LOGGER.error(
                        "event=config.profile.ui_delete_failed trace_id={} module=config class=CfmClient method=deleteProfile error_code=CFM_PROFILE_DELETE_FAILED outcome=failure",
                        traceId,
                        exception
                    );
                    notifyPlayer(minecraft, "CFM_PROFILE_DELETE_FAILED", traceId);
                }
            }
        };
    }

    public static boolean handleHudMouseScroll(double verticalDelta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.screen != null || minecraft.level == null || !MENU_OVERLAY.isActive()) {
            return false;
        }
        return MENU_OVERLAY.onMouseScroll(verticalDelta);
    }

    public static boolean handleHudMouseButton(MouseButtonInfo buttonInfo, int action) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || buttonInfo == null || minecraft.screen != null || minecraft.level == null) {
            return false;
        }

        if (matchesMouseButton(OPEN_MENU, buttonInfo.button())) {
            if (action == GLFW.GLFW_PRESS) {
                boolean rising = MENU_KEY_EDGE.update(true);
                if (MENU_OVERLAY.isActive()) {
                    if (ACTIVATION.mode() == MenuActivationState.Mode.TOGGLE && rising) {
                        ACTIVATION.toggle();
                        MENU_OVERLAY.close("toggle");
                    }
                } else if (settings.activationMode() == MenuActivationState.Mode.HOLD) {
                    if (ACTIVATION.updateHold(true) && ACTIVATION.isOpen()) {
                        openMenu(minecraft, MenuActivationState.Mode.HOLD, CategoryCatalog.ROOT_CATEGORY);
                    }
                } else if (rising) {
                    ACTIVATION.toggle();
                    if (ACTIVATION.isOpen()) {
                        openMenu(minecraft, MenuActivationState.Mode.TOGGLE, CategoryCatalog.ROOT_CATEGORY);
                    }
                }
                return true;
            }
            if (action == GLFW.GLFW_RELEASE) {
                MENU_KEY_EDGE.update(false);
                if (MENU_OVERLAY.isActive() && ACTIVATION.mode() == MenuActivationState.Mode.HOLD) {
                    if (ACTIVATION.updateHold(false)) {
                        MENU_OVERLAY.closeFromHoldRelease();
                    }
                } else {
                    ACTIVATION.syncHoldReleased(false);
                }
                return true;
            }
            return false;
        }

        if (!MENU_OVERLAY.isActive() || action != GLFW.GLFW_PRESS) {
            return false;
        }

        if (buttonInfo.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            boolean editModifierHeld = isEditModifierDown(minecraft);
            return MENU_OVERLAY.onLeftClick(editModifierHeld);
        }
        if (buttonInfo.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            return MENU_OVERLAY.onRightClick();
        }
        return false;
    }

    private static ProfileContext resolveCurrentContext(Minecraft minecraft) {
        if (minecraft == null || minecraft.level == null) {
            return ProfileContext.global();
        }
        if (minecraft.hasSingleplayerServer() && minecraft.getSingleplayerServer() != null) {
            IntegratedServer server = minecraft.getSingleplayerServer();
            String worldName = server.getWorldData().getLevelName();
            String worldPath = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString();
            return ProfileContext.forWorld(worldName, worldPath);
        }
        ServerData serverData = minecraft.getCurrentServer();
        if (serverData != null) {
            return ProfileContext.forServer(serverData.name, serverData.ip);
        }
        return ProfileContext.global();
    }

    private static void syncContextIfChanged(Minecraft minecraft) {
        ProfileContext resolved = resolveCurrentContext(minecraft);
        if (!resolved.equals(activeContext)) {
            activeContext = resolved;
            reloadContextAsync(resolved);
        }
    }

    public static void onEndClientTick(Minecraft minecraft) {
        KEYBIND_DRIVER.onClientTick();
        syncContextIfChanged(minecraft);

        if (minecraft.player == null || minecraft.level == null) {
            if (MENU_OVERLAY.isActive()) {
                MENU_OVERLAY.close("world_unavailable");
            }
            if (minecraft.screen instanceof CfmRadialMenuScreen radialScreen) {
                radialScreen.closeQuietly("world_unavailable");
            }
            KEYBIND_DRIVER.releaseAll();
            ItemUseAction.sharedAutoUseDriver().cancel(minecraft);
            ACTIVATION.reset();
            MENU_KEY_EDGE.reset();
            return;
        }

        ItemUseAction.sharedAutoUseDriver().onClientTick(minecraft, minecraft.screen instanceof CfmRadialMenuScreen);

        if (minecraft.screen instanceof CfmRadialMenuScreen radialScreen) {
            if (MENU_OVERLAY.isActive()) {
                MENU_OVERLAY.close("radial_opened");
            }
            boolean menuKeyDown = isPhysicalKeyDown(minecraft, OPEN_MENU);
            MENU_KEY_EDGE.update(menuKeyDown);
            while (OPEN_MENU.consumeClick()) {
            }
            while (SWITCH_SIDE.consumeClick()) {
            }
            while (OPEN_EDITOR.consumeClick()) {
            }
            if (radialScreen.activationMode() == MenuActivationState.Mode.HOLD && !menuKeyDown) {
                ACTIVATION.syncHoldReleased(false);
                radialScreen.closeFromHoldRelease();
            }
            return;
        }

        if (minecraft.screen != null) {
            if (MENU_OVERLAY.isActive()) {
                MENU_OVERLAY.close("screen_opened");
            }
            ACTIVATION.close();
            boolean menuKeyDown = isPhysicalKeyDown(minecraft, OPEN_MENU);
            ACTIVATION.syncHoldReleased(menuKeyDown);
            MENU_KEY_EDGE.update(menuKeyDown);
            while (OPEN_MENU.consumeClick()) {
            }
            while (SWITCH_SIDE.consumeClick()) {
            }
            while (OPEN_EDITOR.consumeClick()) {
            }
            return;
        }

        while (SWITCH_SIDE.consumeClick()) {
            if (MENU_OVERLAY.isActive()) {
                cycleSideFromOverlay(minecraft);
            }
        }

        if (OPEN_EDITOR.consumeClick()) {
            while (OPEN_EDITOR.consumeClick()) {
            }
            String category = MENU_OVERLAY.isActive() ? MENU_OVERLAY.currentCategory() : CategoryCatalog.ROOT_CATEGORY;
            if (MENU_OVERLAY.isActive()) {
                MENU_OVERLAY.close("open_editor");
            }
            ACTIVATION.close();
            openEditor(minecraft, category, null);
            return;
        }

        boolean menuKeyDown = isPhysicalKeyDown(minecraft, OPEN_MENU);
        boolean menuKeyRising = MENU_KEY_EDGE.update(menuKeyDown);
        boolean menuKeyQueued = OPEN_MENU.consumeClick();
        while (OPEN_MENU.consumeClick()) {
        }

        if (MENU_OVERLAY.isActive()) {
            if (ACTIVATION.mode() == MenuActivationState.Mode.HOLD) {
                if (ACTIVATION.updateHold(menuKeyDown)) {
                    MENU_OVERLAY.closeFromHoldRelease();
                }
            } else if (menuKeyRising || menuKeyQueued) {
                ACTIVATION.toggle();
                MENU_OVERLAY.close("toggle");
            }
            return;
        }

        MenuActivationState.Mode configuredMode = settings.activationMode();
        if (configuredMode == MenuActivationState.Mode.HOLD) {
            if (ACTIVATION.updateHold(menuKeyDown) && ACTIVATION.isOpen()) {
                openMenu(minecraft, MenuActivationState.Mode.HOLD, CategoryCatalog.ROOT_CATEGORY);
            }
        } else if (menuKeyRising || menuKeyQueued) {
            ACTIVATION.toggle();
            if (ACTIVATION.isOpen()) {
                openMenu(minecraft, MenuActivationState.Mode.TOGGLE, CategoryCatalog.ROOT_CATEGORY);
            }
        }
    }

    private static void cycleSideFromOverlay(Minecraft minecraft) {
        MenuLayout.Side nextSide = settings.side().next();
        String category = MENU_OVERLAY.currentCategory();
        MenuActivationState.Mode mode = MENU_OVERLAY.activationMode();
        persistSideAsync(nextSide);

        if (nextSide == MenuLayout.Side.CENTER) {
            MENU_OVERLAY.close("switch_side");
            rearmActivationForMode(mode);
            openMenu(minecraft, mode, category);
            return;
        }
        MENU_OVERLAY.switchSide();
    }

    private static void cycleSideFromRadial(Minecraft minecraft, MenuActivationState.Mode mode, String category) {
        MenuLayout.Side nextSide = MenuLayout.Side.CENTER.next();
        persistSideAsync(nextSide);
        rearmActivationForMode(mode);
        openMenu(minecraft, mode, category);
    }

    private static void rearmActivationForMode(MenuActivationState.Mode mode) {
        ACTIVATION.reset();
        if (mode == MenuActivationState.Mode.HOLD) {
            ACTIVATION.updateHold(true);
        } else {
            ACTIVATION.toggle();
        }
    }

    private static void openMenu(Minecraft minecraft, MenuActivationState.Mode mode, String startCategory) {
        syncContextIfChanged(minecraft);
        String traceId = TraceIds.newTraceId();
        CfmSettings activeSettings = settings;
        ProfileContext requestedContext = activeContext;
        String safeCategory = startCategory == null || startCategory.isBlank()
            ? CategoryCatalog.ROOT_CATEGORY
            : startCategory;
        activeProfileFuture.whenComplete((loadedProfile, failure) -> minecraft.execute(() -> {
            if (failure != null) {
                CfmLog.LOGGER.warn(
                    "event=menu.open.unavailable trace_id={} module=menu class=CfmClient method=openMenu error_code=CFM_ACTION_CATALOG_UNAVAILABLE outcome=rejected",
                    traceId
                );
                notifyPlayer(minecraft, "CFM_ACTION_CATALOG_UNAVAILABLE", traceId);
                ACTIVATION.close();
                reloadContextAsync(requestedContext);
                return;
            }
            if (!ACTIVATION.isOpen()
                || ACTIVATION.mode() != mode
                || minecraft.player == null
                || minecraft.level == null
                || minecraft.screen != null) {
                return;
            }

            CategoryCatalog catalog = loadedProfile.catalog();
            String resolvedCategory = catalog.hasCategory(safeCategory) ? safeCategory : CategoryCatalog.ROOT_CATEGORY;
            List<MenuEntry> entries = CATALOG_LOADER.resolveCategory(catalog, resolvedCategory);
            String badge = loadedProfile.sourceProfileName();

            if (activeSettings.side() == MenuLayout.Side.CENTER) {
                CfmRadialMenuScreen.Callbacks radialCallbacks = new CfmRadialMenuScreen.Callbacks(
                    () -> onMenuClosed(minecraft),
                    cat -> cycleSideFromRadial(minecraft, mode, cat),
                    category -> openQuickAdd(minecraft, loadedProfile, category),
                    (category, index) -> openQuickEdit(minecraft, loadedProfile, category, index),
                    category -> openEditor(minecraft, category, null),
                    result -> handleActionFeedback(minecraft, result),
                    category -> CATALOG_LOADER.resolveCategory(catalog, category),
                    () -> isEditModifierDown(minecraft),
                    key -> matchesKeyCode(OPEN_MENU, key),
                    button -> matchesMouseButton(OPEN_MENU, button),
                    key -> matchesKeyCode(SWITCH_SIDE, key),
                    key -> matchesKeyCode(OPEN_EDITOR, key),
                    CfmClient::editModifierDisplayName
                );
                minecraft.setScreen(new CfmRadialMenuScreen(
                    entries,
                    mode,
                    resolvedCategory,
                    badge,
                    radialCallbacks
                ));
                CfmLog.LOGGER.info(
                    "event=menu.open trace_id={} module=menu class=CfmClient method=openMenu mode={} side=center scope={} source_profile={} entry_count={} status=success",
                    traceId,
                    mode.name().toLowerCase(Locale.ROOT),
                    loadedProfile.context().scope().name().toLowerCase(Locale.ROOT),
                    loadedProfile.sourceProfileName(),
                    entries.size()
                );
                return;
            }

            CfmMenuOverlay.Callbacks callbacks = new CfmMenuOverlay.Callbacks(
                () -> onMenuClosed(minecraft),
                CfmClient::persistSideAsync,
                category -> openQuickAdd(minecraft, loadedProfile, category),
                (category, index) -> openQuickEdit(minecraft, loadedProfile, category, index),
                result -> handleActionFeedback(minecraft, result),
                category -> CATALOG_LOADER.resolveCategory(catalog, category),
                () -> isEditModifierDown(minecraft),
                CfmClient::editModifierDisplayName
            );

            MENU_OVERLAY.open(
                entries,
                mode,
                activeSettings.side(),
                resolvedCategory,
                badge,
                callbacks
            );
            CfmLog.LOGGER.info(
                "event=menu.open trace_id={} module=menu class=CfmClient method=openMenu mode={} side={} scope={} source_profile={} entry_count={} status=success",
                traceId,
                mode.name().toLowerCase(Locale.ROOT),
                activeSettings.side().name().toLowerCase(Locale.ROOT),
                loadedProfile.context().scope().name().toLowerCase(Locale.ROOT),
                loadedProfile.sourceProfileName(),
                entries.size()
            );
        }));
    }

    private static void openQuickAdd(
        Minecraft minecraft,
        ProfileStore.LoadedContextProfile loadedProfile,
        String category
    ) {
        if (minecraft == null || profileStore == null) {
            return;
        }
        AtomicReference<CategoryCatalog> liveCatalog = new AtomicReference<>(loadedProfile.catalog());
        ProfileContext targetContext = loadedProfile.context();
        String sourceProfile = loadedProfile.sourceProfileName();

        ActionEditScreen.CategoryController controller = createQuickCategoryController(
            minecraft,
            liveCatalog,
            targetContext,
            sourceProfile
        );

        minecraft.setScreen(new ActionEditScreen(
            null,
            CfmActionApi.registry(),
            controller,
            category,
            null,
            (targetCategory, record) -> {
                CategoryCatalog updated = liveCatalog.updateAndGet(
                    catalog -> catalog.withAppliedAction(category, -1, null, targetCategory, record)
                );
                saveQuickChangeAsync(minecraft, targetContext, sourceProfile, updated, "quick_add");
            }
        ));
    }

    private static void openQuickEdit(
        Minecraft minecraft,
        ProfileStore.LoadedContextProfile loadedProfile,
        String category,
        int index
    ) {
        if (minecraft == null || profileStore == null) {
            return;
        }
        CategoryCatalog initialCatalog = loadedProfile.catalog();
        List<MenuItemRecord> entries = initialCatalog.entriesIn(category);
        if (index < 0 || index >= entries.size()) {
            return;
        }
        MenuItemRecord originalRecord = entries.get(index);
        AtomicReference<CategoryCatalog> liveCatalog = new AtomicReference<>(initialCatalog);
        ProfileContext targetContext = loadedProfile.context();
        String sourceProfile = loadedProfile.sourceProfileName();

        ActionEditScreen.CategoryController controller = createQuickCategoryController(
            minecraft,
            liveCatalog,
            targetContext,
            sourceProfile
        );

        minecraft.setScreen(new ActionEditScreen(
            null,
            CfmActionApi.registry(),
            controller,
            category,
            originalRecord,
            (targetCategory, updatedRecord) -> {
                CategoryCatalog updated = liveCatalog.updateAndGet(
                    catalog -> catalog.withAppliedAction(category, index, originalRecord, targetCategory, updatedRecord)
                );
                saveQuickChangeAsync(minecraft, targetContext, sourceProfile, updated, "quick_edit");
            },
            () -> {
                CategoryCatalog updated = liveCatalog.updateAndGet(
                    catalog -> catalog.withRemovedAction(category, index, originalRecord)
                );
                saveQuickChangeAsync(minecraft, targetContext, sourceProfile, updated, "quick_delete");
            }
        ));
    }

    private static ActionEditScreen.CategoryController createQuickCategoryController(
        Minecraft minecraft,
        AtomicReference<CategoryCatalog> liveCatalog,
        ProfileContext targetContext,
        String sourceProfile
    ) {
        return new ActionEditScreen.CategoryController() {
            @Override
            public List<String> customCategories() {
                return liveCatalog.get().customCategoryNames();
            }

            @Override
            public int entryCount(String category) {
                return liveCatalog.get().entriesIn(category).size();
            }

            @Override
            public boolean existsIgnoreCase(String name) {
                return liveCatalog.get().hasCategoryIgnoreCase(name);
            }

            @Override
            public void onCreateCategory(String name, String iconId) {
                CategoryCatalog updated = liveCatalog.updateAndGet(catalog -> catalog.withCreatedCategory(name, iconId));
                saveQuickChangeAsync(minecraft, targetContext, sourceProfile, updated, "category_create");
            }

            @Override
            public void onDeleteCategory(String name) {
                CategoryCatalog updated = liveCatalog.updateAndGet(catalog -> catalog.withDeletedCategoryCascade(name));
                saveQuickChangeAsync(minecraft, targetContext, sourceProfile, updated, "category_delete");
            }
        };
    }

    private static void saveQuickChangeAsync(
        Minecraft minecraft,
        ProfileContext targetContext,
        String sourceProfile,
        CategoryCatalog updatedCatalog,
        String operation
    ) {
        String traceId = TraceIds.newTraceId();
        String effectiveSource = targetContext.scope() != ProfileScope.GLOBAL
            ? ProfileStore.LOCAL_CUSTOM_PROFILE_NAME
            : sourceProfile;
        CompletableFuture.runAsync(() -> {
            try {
                ProfileStore.LoadedContextProfile saved = profileStore.saveContextCatalog(
                    targetContext,
                    effectiveSource,
                    updatedCatalog,
                    traceId
                );
                if (targetContext.equals(activeContext)) {
                    reloadContextAsync(targetContext);
                }
                CfmLog.LOGGER.info(
                    "event=menu.{}.saved trace_id={} module=config class=CfmClient method=saveQuickChangeAsync scope={} source_profile={} status=success",
                    operation,
                    traceId,
                    saved.context().scope().name().toLowerCase(Locale.ROOT),
                    saved.sourceProfileName()
                );
            } catch (Exception exception) {
                CfmLog.LOGGER.error(
                    "event=menu.{}.save_failed trace_id={} module=config class=CfmClient method=saveQuickChangeAsync error_code=CFM_SAVE_FAILED outcome=failure",
                    operation,
                    traceId,
                    exception
                );
                minecraft.execute(() -> notifyPlayer(minecraft, "CFM_SAVE_FAILED", traceId));
            }
        });
    }

    private static void openEditor(Minecraft minecraft, String initialCategory, Screen parentScreen) {
        if (profileStore == null) {
            return;
        }
        syncContextIfChanged(minecraft);
        ProfileContext contextAtOpen = activeContext;
        activeProfileFuture.whenComplete((loadedProfile, failure) -> minecraft.execute(() -> {
            CategoryCatalog initialCatalog = failure == null && loadedProfile != null
                ? loadedProfile.catalog()
                : CategoryCatalog.empty();
            String initialProfile = failure == null && loadedProfile != null
                ? loadedProfile.sourceProfileName()
                : ProfileStore.DEFAULT_PROFILE_NAME;

            minecraft.setScreen(new CfmEditorScreen(
                parentScreen,
                profileStore,
                CfmActionApi.registry(),
                contextAtOpen,
                initialProfile,
                initialCatalog,
                initialCategory,
                savedProfileName -> {
                    if (contextAtOpen.scope() == ProfileScope.GLOBAL
                        && savedProfileName != null
                        && !savedProfileName.isBlank()
                        && !settings.activeProfile().equalsIgnoreCase(savedProfileName)) {
                        settings = settings.withActiveProfile(savedProfileName);
                        persistSettingsAsync(settings);
                    }
                    if (contextAtOpen.equals(activeContext)) {
                        reloadContextAsync(contextAtOpen);
                    }
                }
            ));
        }));
    }

    private static void reloadContextAsync(ProfileContext context) {
        if (profileStore == null) {
            return;
        }
        ProfileContext effectiveContext = context == null ? ProfileContext.global() : context;
        String globalProfile = settings.activeProfile();
        String traceId = TraceIds.newTraceId();
        CfmLog.LOGGER.debug(
            "event=config.action_catalog.load.started trace_id={} module=config class=CfmClient method=reloadContextAsync scope={} status=started",
            traceId,
            effectiveContext.scope().name().toLowerCase(Locale.ROOT)
        );
        CompletableFuture<ProfileStore.LoadedContextProfile> future = CompletableFuture.supplyAsync(() -> {
            try {
                return profileStore.loadContextCatalog(effectiveContext, globalProfile);
            } catch (Exception exception) {
                throw new CompletionException(exception);
            }
        });
        activeProfileFuture = future;
        future.whenComplete((loaded, failure) -> {
            if (failure != null) {
                Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                    ? failure.getCause()
                    : failure;
                CfmLog.LOGGER.error(
                    "event=config.action_catalog.load.failed trace_id={} module=config class=CfmClient method=reloadContextAsync error_code=CFM_ACTION_CATALOG_LOAD_FAILED outcome=failure",
                    traceId,
                    cause
                );
                return;
            }
            CfmLog.LOGGER.info(
                "event=config.action_catalog.load.completed trace_id={} module=config class=CfmClient method=reloadContextAsync scope={} source_profile={} context_override={} entry_count={} status=success",
                traceId,
                loaded.context().scope().name().toLowerCase(Locale.ROOT),
                loaded.sourceProfileName(),
                loaded.hasContextOverride(),
                loaded.catalog().totalEntryCount()
            );
        });
    }

    private static void persistSideAsync(MenuLayout.Side nextSide) {
        if (nextSide == null) {
            return;
        }
        CfmSettings updated = settings.withSide(nextSide);
        settings = updated;
        persistSettingsAsync(updated);
    }

    private static void persistSettingsAsync(CfmSettings updated) {
        if (profileStore == null || updated == null) {
            return;
        }
        String traceId = TraceIds.newTraceId();
        CompletableFuture.runAsync(() -> {
            try {
                profileStore.saveSettings(updated, traceId);
                CfmLog.LOGGER.info(
                    "event=config.settings.saved trace_id={} module=config class=CfmClient method=persistSettingsAsync mode={} side={} show_feedback={} status=success",
                    traceId,
                    updated.activationMode().name().toLowerCase(Locale.ROOT),
                    updated.side().name().toLowerCase(Locale.ROOT),
                    updated.showActionFeedback()
                );
            } catch (Exception exception) {
                CfmLog.LOGGER.warn(
                    "event=config.settings.save_failed trace_id={} module=config class=CfmClient method=persistSettingsAsync error_code=CFM_SETTINGS_SAVE_FAILED outcome=failure",
                    traceId,
                    exception
                );
            }
        });
    }

    private static void handleActionFeedback(Minecraft minecraft, ActionDispatchResult result) {
        if (result == null || result.outcome() == ActionOutcome.SUCCESS || !settings.showActionFeedback()) {
            return;
        }
        notifyPlayer(minecraft, result.errorCode(), result.traceId());
    }

    private static void notifyPlayer(Minecraft minecraft, String errorCode, String traceId) {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        minecraft.player.displayClientMessage(
            CfmNotice.format(errorCode, traceId).message(),
            true
        );
    }

    private static String editModifierDisplayName() {
        if (EDIT_MODIFIER.isUnbound()) {
            return "";
        }
        return EDIT_MODIFIER.getTranslatedKeyMessage().getString();
    }

    private static boolean matchesKeyCode(KeyMapping mapping, int keyCode) {
        if (mapping == null || mapping.isUnbound()) {
            return false;
        }
        InputConstants.Key boundKey = boundKeyOf(mapping);
        return boundKey != null
            && boundKey.getType() == InputConstants.Type.KEYSYM
            && boundKey.getValue() == keyCode;
    }

    private static boolean matchesMouseButton(KeyMapping mapping, int button) {
        if (mapping == null || mapping.isUnbound()) {
            return false;
        }
        InputConstants.Key boundKey = boundKeyOf(mapping);
        return boundKey != null
            && boundKey.getType() == InputConstants.Type.MOUSE
            && boundKey.getValue() == button;
    }

    private static boolean isEditModifierDown(Minecraft minecraft) {
        if (isPhysicalKeyDown(minecraft, EDIT_MODIFIER)) {
            return true;
        }
        if (matchesKeyCode(EDIT_MODIFIER, GLFW.GLFW_KEY_LEFT_SHIFT)
            && minecraft != null
            && minecraft.getWindow() != null) {
            return InputConstants.isKeyDown(minecraft.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
        }
        return false;
    }

    private static boolean isPhysicalKeyDown(Minecraft minecraft, KeyMapping mapping) {
        if (minecraft == null || mapping == null || mapping.isUnbound()) {
            return false;
        }
        InputConstants.Key boundKey = boundKeyOf(mapping);
        if (boundKey == null || boundKey.equals(InputConstants.UNKNOWN)) {
            return false;
        }
        Window window = minecraft.getWindow();
        if (window == null) {
            return false;
        }
        if (boundKey.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window.handle(), boundKey.getValue()) == GLFW.GLFW_PRESS;
        }
        if (boundKey.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(window, boundKey.getValue());
        }
        return false;
    }

    private static InputConstants.Key boundKeyOf(KeyMapping mapping) {
        if (mapping instanceof KeyMappingAccessor accessor) {
            return accessor.cfm$getKey();
        }
        return mapping.getDefaultKey();
    }

    private static void onMenuClosed(Minecraft minecraft) {
        ACTIVATION.close();
        if (minecraft != null) {
            MENU_KEY_EDGE.update(isPhysicalKeyDown(minecraft, OPEN_MENU));
        }
    }
}
