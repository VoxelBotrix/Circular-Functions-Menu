package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.builtin.ItemUseAction;
import dev.voxelbotrix.cfm.action.builtin.ItemUseMode;
import dev.voxelbotrix.cfm.menu.MenuEntry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionCatalogLoaderTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @TempDir
    Path temporaryDirectory;

    @Test
    void missingCatalogIsCreatedEmptyWithoutDemoActions() throws IOException {
        Path config = temporaryDirectory.resolve("config/cfm/actions.json5");

        assertTrue(new ActionCatalogLoader().load(config).isEmpty());
        assertTrue(Files.readString(config).contains("actions: []"));
    }

    @Test
    void parsesUserAuthoredJson5ItemUseEntriesWithModeAndCustomData() throws IOException {
        Path config = temporaryDirectory.resolve("actions.json5");
        Files.writeString(config, """
            {
              // JSON5 comments and single-quoted strings are accepted.
              actions: [
                { type: 'cfm:item_use', label: 'Pearl', item: 'minecraft:ender_pearl' },
                { type: 'cfm:item_use', label: 'Elixir', item: 'minecraft:potion', itemMode: 'only_use', itemData: '{"minecraft:custom_name":"Elixir"}' },
              ],
            }
            """);

        List<MenuEntry> entries = new ActionCatalogLoader().load(config);

        assertEquals(2, entries.size());
        assertEquals("Pearl", entries.getFirst().label());
        assertEquals(ActionCatalogLoader.ACTION_TYPE_ITEM_USE, entries.getFirst().actionType());
        assertEquals("minecraft:ender_pearl", entries.getFirst().iconId());
        ItemUseAction firstAction = assertInstanceOf(ItemUseAction.class, entries.getFirst().action());
        assertEquals(ItemUseMode.DEFAULT, firstAction.mode());
        assertEquals("", firstAction.itemData());

        MenuEntry second = entries.get(1);
        ItemUseAction secondAction = assertInstanceOf(ItemUseAction.class, second.action());
        assertEquals(ItemUseMode.ONLY_USE, secondAction.mode());
        assertEquals("{\"minecraft:custom_name\":\"Elixir\"}", secondAction.itemData());
        assertEquals(secondAction.itemData(), second.iconData());
    }

    @Test
    void preservesUnknownActionTypesAsDisabledEntriesWithoutModifyingUserFile() throws IOException {
        Path config = temporaryDirectory.resolve("actions.json5");
        String source = "{ actions: [{ type: 'external:custom_tool', label: 'Tool', customArg: 42 }] }";
        Files.writeString(config, source);

        List<MenuEntry> entries = new ActionCatalogLoader().load(config);

        assertEquals(1, entries.size());
        assertEquals("Tool", entries.getFirst().label());
        assertEquals("external:custom_tool", entries.getFirst().actionType());
        assertFalse(entries.getFirst().isAvailable());
        assertEquals("CFM_PROVIDER_UNAVAILABLE", entries.getFirst().availability().reasonCode());
        assertEquals(ActionOutcome.UNAVAILABLE, entries.getFirst().action().execute("cfm-test-unknown"));
        assertEquals(source, Files.readString(config));
    }

    @Test
    void rejectsInvalidBuiltinItemUseAndLeavesUserFileUntouched() throws IOException {
        Path config = temporaryDirectory.resolve("actions.json5");
        String source = "{ actions: [{ type: 'cfm:item_use', label: 'x', item: 'minecraft:air' }] }";
        Files.writeString(config, source);

        assertThrows(IllegalArgumentException.class, () -> new ActionCatalogLoader().load(config));
        assertEquals(source, Files.readString(config));
    }
}
