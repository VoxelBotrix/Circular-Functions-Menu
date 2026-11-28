package dev.voxelbotrix.cfm.api;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.config.ActionCatalogLoader;
import dev.voxelbotrix.cfm.config.CategoryCatalog;
import dev.voxelbotrix.cfm.config.MenuItemRecord;
import dev.voxelbotrix.cfm.menu.MenuEntry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CfmActionApiTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void externalProviderCanRegisterExecuteAndUnregisterSafely() {
        CfmActionRegistry registry = new CfmActionRegistry();
        AtomicReference<String> receivedTrace = new AtomicReference<>();
        AtomicReference<String> receivedArg = new AtomicReference<>();

        CfmActionProvider externalProvider = new CfmActionProvider() {
            @Override
            public String actionTypeId() {
                return "demo_mod:ping";
            }

            @Override
            public String displayName() {
                return "Demo Ping";
            }

            @Override
            public CfmActionResult execute(ActionPayload payload, ActionExecutionContext context) {
                receivedTrace.set(context.traceId());
                receivedArg.set(payload.getString("target").orElse(""));
                return CfmActionResult.success();
            }
        };

        registry.register(externalProvider);
        assertThrows(IllegalStateException.class, () -> registry.register(externalProvider));

        CategoryCatalog catalog = CategoryCatalog.ofMain(List.of(
            new MenuItemRecord("Ping", "", "demo_mod:ping", ActionPayload.of(Map.of("target", "beacon")))
        ));
        ActionCatalogLoader loader = new ActionCatalogLoader(registry);

        List<MenuEntry> activeEntries = loader.resolveCategory(catalog, CategoryCatalog.ROOT_CATEGORY);
        assertEquals(1, activeEntries.size());
        assertTrue(activeEntries.getFirst().isAvailable());
        activeEntries.getFirst().action().execute("cfm-ext-123456");
        assertEquals("cfm-ext-123456", receivedTrace.get());
        assertEquals("beacon", receivedArg.get());

        assertTrue(registry.unregister("demo_mod:ping"));
        assertFalse(registry.unregister("demo_mod:ping"));

        List<MenuEntry> afterUnregister = loader.resolveCategory(catalog, CategoryCatalog.ROOT_CATEGORY);
        assertEquals(1, afterUnregister.size());
        assertFalse(afterUnregister.getFirst().isAvailable());
        assertEquals("CFM_PROVIDER_UNAVAILABLE", afterUnregister.getFirst().availability().reasonCode());
    }

    @Test
    void rejectsNonNamespacedProviderIds() {
        CfmActionRegistry registry = new CfmActionRegistry();
        assertThrows(IllegalArgumentException.class, () -> CfmActionRegistry.validateActionTypeId("invalid_no_colon"));
        assertThrows(IllegalArgumentException.class, () -> CfmActionRegistry.validateActionTypeId("UpperCase:Bad"));
        assertEquals("my_mod:do_thing", CfmActionRegistry.validateActionTypeId("my_mod:do_thing"));
        assertTrue(registry.registeredTypeIds().isEmpty());
    }
}
