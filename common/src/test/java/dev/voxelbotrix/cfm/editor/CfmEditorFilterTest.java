package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionPayload;
import dev.voxelbotrix.cfm.config.MenuItemRecord;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CfmEditorFilterTest {
    private static final MenuItemRecord CATEGORY_RECORD = new MenuItemRecord(
        "Command",
        "minecraft:command_block",
        BuiltinActionIds.CATEGORY,
        ActionPayload.of(Map.of("category", "Command"))
    );
    private static final MenuItemRecord ITEM_RECORD = new MenuItemRecord(
        "Pearl Escape",
        "minecraft:ender_pearl",
        BuiltinActionIds.ITEM_USE,
        ActionPayload.of(Map.of("item", "minecraft:ender_pearl", "itemMode", "only_use"))
    );
    private static final MenuItemRecord KEY_RECORD = new MenuItemRecord(
        "Jump",
        "minecraft:feather",
        BuiltinActionIds.KEYBIND,
        ActionPayload.of(Map.of("key", "key.jump"))
    );
    private static final MenuItemRecord COMMAND_RECORD = new MenuItemRecord(
        "Clear Weather",
        "",
        BuiltinActionIds.COMMAND,
        ActionPayload.of(Map.of("command", "/weather clear"))
    );

    @Test
    void actionFilterCyclesThroughAllExpectedTypes() {
        assertEquals(CfmEditorScreen.ActionFilter.CATEGORY, CfmEditorScreen.ActionFilter.NONE.next());
        assertEquals(CfmEditorScreen.ActionFilter.ITEM, CfmEditorScreen.ActionFilter.CATEGORY.next());
        assertEquals(CfmEditorScreen.ActionFilter.KEY, CfmEditorScreen.ActionFilter.ITEM.next());
        assertEquals(CfmEditorScreen.ActionFilter.COMMAND, CfmEditorScreen.ActionFilter.KEY.next());
        assertEquals(CfmEditorScreen.ActionFilter.NONE, CfmEditorScreen.ActionFilter.COMMAND.next());
    }

    @Test
    void matchesSearchAndFilterSupportsTypeFilteringAndPayloadSearch() {
        assertTrue(CfmEditorScreen.matchesSearchAndFilter(CATEGORY_RECORD, "", CfmEditorScreen.ActionFilter.NONE));
        assertTrue(CfmEditorScreen.matchesSearchAndFilter(CATEGORY_RECORD, "", CfmEditorScreen.ActionFilter.CATEGORY));
        assertFalse(CfmEditorScreen.matchesSearchAndFilter(COMMAND_RECORD, "", CfmEditorScreen.ActionFilter.CATEGORY));

        assertTrue(CfmEditorScreen.matchesSearchAndFilter(ITEM_RECORD, "ender_pearl", CfmEditorScreen.ActionFilter.ITEM));
        assertTrue(CfmEditorScreen.matchesSearchAndFilter(ITEM_RECORD, "ONLY_USE", CfmEditorScreen.ActionFilter.ITEM));
        assertFalse(CfmEditorScreen.matchesSearchAndFilter(KEY_RECORD, "ender_pearl", CfmEditorScreen.ActionFilter.NONE));

        assertTrue(CfmEditorScreen.matchesSearchAndFilter(KEY_RECORD, "key.jump", CfmEditorScreen.ActionFilter.KEY));
        assertFalse(CfmEditorScreen.matchesSearchAndFilter(KEY_RECORD, "key.jump", CfmEditorScreen.ActionFilter.COMMAND));

        assertTrue(CfmEditorScreen.matchesSearchAndFilter(COMMAND_RECORD, "weather", CfmEditorScreen.ActionFilter.COMMAND));
        assertFalse(CfmEditorScreen.matchesSearchAndFilter(null, "", CfmEditorScreen.ActionFilter.NONE));
    }
}
