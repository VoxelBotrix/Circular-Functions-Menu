package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionPayload;
import dev.voxelbotrix.cfm.menu.MenuActivationState;
import dev.voxelbotrix.cfm.menu.MenuLayout;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileStoreTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @TempDir
    Path tempDir;

    @Test
    void unifiedNamedProfilesSaveListLoadOverwriteDeleteAndFallbackCleanly() throws IOException {
        ProfileStore store = new ProfileStore(tempDir.resolve("cfm"), new ActionCatalogLoader());
        CategoryCatalog defaultCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Jump", "", BuiltinActionIds.KEYBIND, ActionPayload.of(Map.of("key", "key.jump")))
        ));
        CategoryCatalog pvpCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Sprint", "", BuiltinActionIds.KEYBIND, ActionPayload.of(Map.of("key", "key.sprint"))),
            new MenuItemRecord("Drop", "", BuiltinActionIds.KEYBIND, ActionPayload.of(Map.of("key", "key.drop")))
        ));
        CategoryCatalog unicodeCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Build", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/gamemode creative")))
        ));

        store.saveNamedProfile(ProfileStore.DEFAULT_PROFILE_NAME, defaultCatalog, "cfm-n-1");
        ProfileStore.NamedProfile savedPvp = store.saveNamedProfile("PvP Arena", pvpCatalog, "cfm-n-2");
        ProfileStore.NamedProfile savedUnicode = store.saveNamedProfile("Xây Dựng", unicodeCatalog, "cfm-n-3");

        assertFalse(savedPvp.isDefault());
        assertEquals("PvP Arena", savedPvp.displayName());
        assertEquals(2, savedPvp.entryCount());
        assertEquals("Xây Dựng", savedUnicode.displayName());

        Files.writeString(store.namedProfilesDir().resolve("broken.json5"), "{ not valid json5", StandardCharsets.UTF_8);

        List<ProfileStore.NamedProfile> listed = store.listNamedProfiles();
        assertEquals(3, listed.size());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, listed.get(0).displayName());
        assertEquals("PvP Arena", listed.get(1).displayName());
        assertEquals("Xây Dựng", listed.get(2).displayName());

        ProfileStore.LoadedNamedProfile loaded = store.loadActiveNamedProfile("pvp arena");
        assertEquals("PvP Arena", loaded.displayName());
        assertEquals(2, loaded.catalog().totalEntryCount());

        assertFalse(store.deleteNamedProfile(ProfileStore.DEFAULT_PROFILE_NAME, "cfm-n-del0"));
        assertTrue(store.deleteNamedProfile("PvP Arena", "cfm-n-del1"));

        ProfileStore.LoadedNamedProfile fallback = store.loadActiveNamedProfile("PvP Arena");
        assertTrue(fallback.isDefault());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, fallback.displayName());
        assertEquals(1, fallback.catalog().totalEntryCount());
    }

    @Test
    void perServerAndWorldEditsDetachToHiddenCustomWithoutCollidingWithDefaultOrOtherWorlds() throws IOException {
        ProfileStore store = new ProfileStore(tempDir.resolve("cfm"), new ActionCatalogLoader());
        ProfileContext serverA = ProfileContext.forServer("SMP Alpha", "192.168.10.1:25565");
        ProfileContext serverB = ProfileContext.forServer("SMP Beta", "192.168.10.2:25565");
        ProfileContext worldOne = ProfileContext.forWorld("Survival One", "/saves/survival-one");

        ProfileStore.LoadedContextProfile initialA = store.loadContextCatalog(serverA, ProfileStore.DEFAULT_PROFILE_NAME);
        assertFalse(initialA.hasContextOverride());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, initialA.sourceProfileName());
        assertEquals(0, initialA.catalog().totalEntryCount());

        CategoryCatalog editedA = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Alpha Spawn", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/spawn"))),
            new MenuItemRecord("Alpha Home", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/home")))
        ));
        ProfileStore.LoadedContextProfile savedA = store.saveContextCatalog(serverA, initialA.sourceProfileName(), editedA, "cfm-ctx-1");
        assertEquals(ProfileStore.LOCAL_CUSTOM_PROFILE_NAME, savedA.sourceProfileName());
        assertTrue(savedA.hasContextOverride());

        List<ProfileStore.NamedProfile> listedAfterAutoSave = store.listNamedProfiles();
        assertEquals(1, listedAfterAutoSave.size());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, listedAfterAutoSave.getFirst().displayName());
        assertEquals(0, listedAfterAutoSave.getFirst().entryCount());

        ProfileStore.LoadedContextProfile freshB = store.loadContextCatalog(serverB, ProfileStore.DEFAULT_PROFILE_NAME);
        assertFalse(freshB.hasContextOverride());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, freshB.sourceProfileName());
        assertEquals(0, freshB.catalog().totalEntryCount());

        CategoryCatalog editedB = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Beta Hub", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/hub")))
        ));
        store.saveContextCatalog(serverB, ProfileStore.LOCAL_CUSTOM_PROFILE_NAME, editedB, "cfm-ctx-1b");

        ProfileStore.LoadedContextProfile rejoinedA = store.loadContextCatalog(serverA, ProfileStore.DEFAULT_PROFILE_NAME);
        assertTrue(rejoinedA.hasContextOverride());
        assertEquals(ProfileStore.LOCAL_CUSTOM_PROFILE_NAME, rejoinedA.sourceProfileName());
        assertEquals(2, rejoinedA.catalog().totalEntryCount());
        assertEquals("Alpha Spawn", rejoinedA.catalog().entriesIn("main").getFirst().label());

        ProfileStore.LoadedContextProfile freshWorld = store.loadContextCatalog(worldOne, ProfileStore.DEFAULT_PROFILE_NAME);
        assertFalse(freshWorld.hasContextOverride());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, freshWorld.sourceProfileName());
        assertEquals(0, freshWorld.catalog().totalEntryCount());

        store.saveNamedProfile("PvP Preset", editedA, "cfm-ctx-2");
        List<ProfileStore.NamedProfile> listedAfterExplicitSave = store.listNamedProfiles();
        assertEquals(2, listedAfterExplicitSave.size());
        assertEquals("PvP Preset", listedAfterExplicitSave.get(1).displayName());

        ProfileStore.LoadedContextProfile appliedToB = store.applyNamedProfileToContext(serverB, "PvP Preset", "cfm-ctx-3");
        assertTrue(appliedToB.hasContextOverride());
        assertEquals("PvP Preset", appliedToB.sourceProfileName());
        assertEquals(2, appliedToB.catalog().totalEntryCount());

        CategoryCatalog tweakedB = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Beta Only", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/lobby")))
        ));
        ProfileStore.LoadedContextProfile detachedB = store.saveContextCatalog(
            serverB,
            ProfileStore.LOCAL_CUSTOM_PROFILE_NAME,
            tweakedB,
            "cfm-ctx-4"
        );
        assertEquals(ProfileStore.LOCAL_CUSTOM_PROFILE_NAME, detachedB.sourceProfileName());

        CategoryCatalog untouchedPreset = store.loadNamedProfile("PvP Preset");
        assertEquals(2, untouchedPreset.totalEntryCount());
        assertEquals("Alpha Spawn", untouchedPreset.entriesIn("main").getFirst().label());
        assertEquals(0, store.loadNamedProfile(ProfileStore.DEFAULT_PROFILE_NAME).totalEntryCount());

        ProfileStore.LoadedContextProfile resetB = store.applyNamedProfileToContext(
            serverB,
            ProfileStore.DEFAULT_PROFILE_NAME,
            "cfm-ctx-5"
        );
        assertFalse(resetB.hasContextOverride());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, resetB.sourceProfileName());
        assertEquals(0, resetB.catalog().totalEntryCount());
        assertFalse(store.hasContextOverride(serverB));
        assertEquals(2, store.listNamedProfiles().size());
    }

    @Test
    void contextOverrideReplacesGlobalWithoutMutatingGlobalAndFallsBackWhenDeleted() throws IOException {
        ProfileStore store = new ProfileStore(tempDir.resolve("cfm"), new ActionCatalogLoader());
        CategoryCatalog globalCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Global Jump", "", BuiltinActionIds.KEYBIND, ActionPayload.of(Map.of("key", "key.jump")))
        ));
        store.saveProfile(ProfileScope.GLOBAL, ProfileContext.global(), globalCatalog, "cfm-prof-1");

        ProfileContext serverContext = ProfileContext.forServer("SMP", "192.168.1.50:25565");
        assertFalse(store.profilePath(serverContext).toString().contains("192.168.1.50"));

        ProfileStore.LoadedProfile fallback = store.loadEffectiveCatalog(serverContext);
        assertEquals(ProfileScope.GLOBAL, fallback.effectiveScope());
        assertFalse(fallback.usingContextOverride());
        assertEquals("Global Jump", fallback.catalog().entriesIn("main").getFirst().label());

        CategoryCatalog serverCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Server Spawn", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/spawn")))
        ));
        store.saveProfile(ProfileScope.SERVER, serverContext, serverCatalog, "cfm-prof-2");

        ProfileStore.LoadedProfile overridden = store.loadEffectiveCatalog(serverContext);
        assertEquals(ProfileScope.SERVER, overridden.effectiveScope());
        assertTrue(overridden.usingContextOverride());
        assertEquals("Server Spawn", overridden.catalog().entriesIn("main").getFirst().label());

        ProfileStore.LoadedProfile untouchedGlobal = store.loadEffectiveCatalog(ProfileContext.global());
        assertEquals("Global Jump", untouchedGlobal.catalog().entriesIn("main").getFirst().label());

        assertTrue(store.deleteContextOverride(serverContext, "cfm-prof-3"));
        ProfileStore.LoadedProfile afterDelete = store.loadEffectiveCatalog(serverContext);
        assertEquals(ProfileScope.GLOBAL, afterDelete.effectiveScope());
        assertEquals("Global Jump", afterDelete.catalog().entriesIn("main").getFirst().label());
    }

    @Test
    void savedWorldAndServerProfilesListLoadDeleteAndRejectUnsafeIds() throws IOException {
        ProfileStore store = new ProfileStore(tempDir.resolve("cfm"), new ActionCatalogLoader());
        ProfileContext worldContext = ProfileContext.forWorld("Survival Base", "/saves/survival");
        ProfileContext serverContext = ProfileContext.forServer("Skyblock SMP", "10.0.0.42:25565");

        CategoryCatalog worldCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Home", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/home"))),
            new MenuItemRecord("Jump", "", BuiltinActionIds.KEYBIND, ActionPayload.of(Map.of("key", "key.jump")))
        ));
        CategoryCatalog serverCatalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Hub", "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", "/hub")))
        ));

        store.saveProfile(ProfileScope.WORLD, worldContext, worldCatalog, "cfm-list-1");
        store.saveProfile(ProfileScope.SERVER, serverContext, serverCatalog, "cfm-list-2");

        Path malformedServer = store.profilePath(ProfileContext.forServer("Broken", "broken-host"));
        Files.writeString(malformedServer, "{ invalid json5", StandardCharsets.UTF_8);

        List<ProfileStore.SavedProfileSummary> worlds = store.listSavedProfiles(ProfileScope.WORLD);
        assertEquals(1, worlds.size());
        assertEquals("Survival Base", worlds.getFirst().displayLabel());
        assertEquals(2, worlds.getFirst().entryCount());

        List<ProfileStore.SavedProfileSummary> servers = store.listSavedProfiles(ProfileScope.SERVER);
        assertEquals(1, servers.size());
        assertEquals("Skyblock SMP", servers.getFirst().displayLabel());
        assertEquals(1, servers.getFirst().entryCount());
        assertFalse(Files.readString(store.profilePath(serverContext), StandardCharsets.UTF_8).contains("10.0.0.42"));

        CategoryCatalog loadedWorld = store.loadSavedProfileById(ProfileScope.WORLD, worlds.getFirst().profileId());
        assertEquals(2, loadedWorld.totalEntryCount());
        assertEquals("Home", loadedWorld.entriesIn("main").getFirst().label());

        assertThrows(IllegalArgumentException.class, () -> store.loadSavedProfileById(ProfileScope.WORLD, "../actions"));
        assertThrows(IllegalArgumentException.class, () -> store.deleteSavedProfileById(ProfileScope.SERVER, "..\\bad", "cfm-bad"));

        assertTrue(store.deleteSavedProfileById(ProfileScope.WORLD, worlds.getFirst().profileId(), "cfm-del-1"));
        assertTrue(store.listSavedProfiles(ProfileScope.WORLD).isEmpty());
    }

    @Test
    void settingsPersistAllFieldsAndFallbackCleanlyForLegacyFiles() throws IOException {
        ProfileStore store = new ProfileStore(tempDir.resolve("cfm"), new ActionCatalogLoader());
        CfmSettings defaults = store.loadSettings();
        assertEquals(MenuLayout.Side.LEFT, defaults.side());
        assertEquals(MenuActivationState.Mode.TOGGLE, defaults.activationMode());
        assertTrue(defaults.hideModHuds());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, defaults.activeProfile());

        store.saveSettings(
            new CfmSettings(MenuLayout.Side.RIGHT, false, MenuActivationState.Mode.HOLD, false, "PvP"),
            "cfm-set-1"
        );
        CfmSettings reloaded = store.loadSettings();
        assertEquals(MenuLayout.Side.RIGHT, reloaded.side());
        assertFalse(reloaded.showActionFeedback());
        assertEquals(MenuActivationState.Mode.HOLD, reloaded.activationMode());
        assertFalse(reloaded.hideModHuds());
        assertEquals("PvP", reloaded.activeProfile());

        store.saveSettings(reloaded.withSide(MenuLayout.Side.CENTER), "cfm-set-center");
        assertEquals(MenuLayout.Side.CENTER, store.loadSettings().side());

        Files.writeString(
            store.settingsPath(),
            "{ side: \"right\", showActionFeedback: false, releaseToSelect: true, samplesSeeded: true, activeProfile: \"Custom\" }\n",
            StandardCharsets.UTF_8
        );
        CfmSettings legacy = store.loadSettings();
        assertEquals(MenuLayout.Side.RIGHT, legacy.side());
        assertFalse(legacy.showActionFeedback());
        assertEquals(MenuActivationState.Mode.TOGGLE, legacy.activationMode());
        assertTrue(legacy.hideModHuds());
        assertEquals(ProfileStore.DEFAULT_PROFILE_NAME, legacy.activeProfile());
    }
}
