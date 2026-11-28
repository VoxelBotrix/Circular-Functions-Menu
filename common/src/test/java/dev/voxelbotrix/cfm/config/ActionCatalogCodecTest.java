package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionPayload;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionCatalogCodecTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void roundTripsNestedCategoriesUnknownActionsAndUnknownTopLevelFields() throws IOException {
        String source = """
            {
              schemaVersion: 1,
              futureFlag: 'keep-me',
              actions: [
                { type: 'cfm:category', label: 'Combat', icon: 'minecraft:diamond_sword', category: 'combat' },
                { type: 'third_party:macro', label: 'Custom Macro', macroId: 'abc-123', repeats: 3 },
              ],
              categories: {
                combat: [
                  { type: 'cfm:item_use', label: 'Pearl', item: 'minecraft:ender_pearl', itemMode: 'only_use', itemData: '{"minecraft:custom_name":"Warp"}' },
                  { type: 'cfm:command', label: 'Heal', command: '/heal @p', clipboard: false },
                ],
              },
            }
            """;

        CategoryCatalog parsed = ActionCatalogCodec.parse(source);
        String serialized = ActionCatalogCodec.serialize(parsed);
        CategoryCatalog reparsed = ActionCatalogCodec.parse(serialized);

        assertEquals(2, reparsed.entriesIn("main").size());
        assertEquals(2, reparsed.entriesIn("combat").size());
        assertEquals("third_party:macro", reparsed.entriesIn("main").get(1).actionType());
        assertEquals("abc-123", reparsed.entriesIn("main").get(1).payload().getString("macroId").orElse(""));
        MenuItemRecord pearlRecord = reparsed.entriesIn("combat").get(0);
        assertEquals("only_use", pearlRecord.payload().getString("itemMode").orElse(""));
        assertEquals("{\"minecraft:custom_name\":\"Warp\"}", pearlRecord.payload().getString("itemData").orElse(""));
        assertTrue(reparsed.unknownTopLevel().containsKey("futureFlag"));
    }

    @Test
    void supportsMoreThanOneThousandStoredEntriesWithoutCap() throws IOException {
        List<MenuItemRecord> many = new ArrayList<>(1_050);
        for (int index = 0; index < 1_050; index++) {
            many.add(new MenuItemRecord(
                "Action " + index,
                "",
                BuiltinActionIds.KEYBIND,
                ActionPayload.of(Map.of("key", "key.jump", "toggle", false))
            ));
        }

        String serialized = ActionCatalogCodec.serialize(CategoryCatalog.ofMain(many));
        CategoryCatalog reparsed = ActionCatalogCodec.parse(serialized);

        assertEquals(1_050, reparsed.entriesIn(CategoryCatalog.ROOT_CATEGORY).size());
        assertEquals("Action 1049", reparsed.entriesIn(CategoryCatalog.ROOT_CATEGORY).get(1_049).label());
    }

    @Test
    void preservesLongItemIdentifiersAndCategoryNamesBeyondDefaultEditBoxLimit() throws IOException {
        String longItemId = "minecraft:waxed_weathered_cut_copper_stairs";
        String longCategory = "building_materials_copper_variants_category";
        MenuItemRecord record = new MenuItemRecord(
            "Waxed Weathered Cut Copper Stairs",
            longItemId,
            BuiltinActionIds.ITEM_USE,
            ActionPayload.of(Map.of("item", longItemId, "itemMode", "only_take"))
        );
        CategoryCatalog catalog = CategoryCatalog.empty().withCategory(longCategory, List.of(record));

        String serialized = ActionCatalogCodec.serialize(catalog);
        CategoryCatalog reparsed = ActionCatalogCodec.parse(serialized);

        MenuItemRecord loaded = reparsed.entriesIn(longCategory).getFirst();
        assertEquals(longItemId, loaded.icon());
        assertEquals(longItemId, loaded.payload().getString("item").orElse(""));
        assertEquals("only_take", loaded.payload().getString("itemMode").orElse(""));
    }

    @Test
    void rejectsInvalidItemModeAndMalformedCatalogRoot() {
        assertThrows(IllegalArgumentException.class, () -> ActionCatalogCodec.parse("[]"));
        assertThrows(IllegalArgumentException.class, () -> ActionCatalogCodec.parse("{ schemaVersion: 1 }"));
        assertThrows(
            IllegalArgumentException.class,
            () -> ActionCatalogCodec.parse("{ actions: [{ type: 'cfm:item_use', label: 'Bad Mode', item: 'minecraft:ender_pearl', itemMode: 'auto_spam' }] }")
        );
    }
}
