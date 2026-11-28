package dev.voxelbotrix.cfm.config;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionPayload;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CategoryCatalogTest {
    @Test
    void creatingCategoryAddsAutoFolderInMainAndCascadeDeleteRemovesCategoryEntriesAndFolder() {
        MenuItemRecord jump = keybind("Jump", "key.jump");
        MenuItemRecord buildCmd = command("Set Stone", "/set stone");

        CategoryCatalog catalog = CategoryCatalog.ofMain(List.of(jump))
            .withCreatedCategory("Building", "minecraft:bricks")
            .withCreatedCategory("Building", "minecraft:bricks");

        assertEquals(List.of("Building"), catalog.customCategoryNames());
        assertTrue(catalog.hasCategoryIgnoreCase("building"));
        assertEquals(2, catalog.entriesIn(CategoryCatalog.ROOT_CATEGORY).size());
        MenuItemRecord folder = catalog.entriesIn(CategoryCatalog.ROOT_CATEGORY).get(1);
        assertEquals("Building", folder.label());
        assertEquals("minecraft:bricks", folder.icon());
        assertEquals(BuiltinActionIds.CATEGORY, folder.actionType());
        assertEquals("Building", folder.payload().getString("category").orElse(""));

        catalog = catalog.withAppliedAction(CategoryCatalog.ROOT_CATEGORY, -1, null, "Building", buildCmd);
        assertEquals(1, catalog.entriesIn("Building").size());
        assertEquals("Set Stone", catalog.entriesIn("Building").getFirst().label());

        CategoryCatalog deleted = catalog.withDeletedCategoryCascade("Building");
        assertFalse(deleted.hasCategory("Building"));
        assertTrue(deleted.customCategoryNames().isEmpty());
        assertEquals(1, deleted.entriesIn(CategoryCatalog.ROOT_CATEGORY).size());
        assertEquals("Jump", deleted.entriesIn(CategoryCatalog.ROOT_CATEGORY).getFirst().label());
    }

    @Test
    void editingActionAndChangingCategoryMovesEntryWithoutDuplicationEvenAfterEarlierCategoryDelete() {
        MenuItemRecord jump = keybind("Jump", "key.jump");
        MenuItemRecord sneak = keybind("Sneak", "key.sneak");

        CategoryCatalog catalog = CategoryCatalog.empty()
            .withCreatedCategory("Automation", "")
            .withCreatedCategory("Utility", "")
            .withAddedEntry(CategoryCatalog.ROOT_CATEGORY, jump)
            .withAddedEntry(CategoryCatalog.ROOT_CATEGORY, sneak);

        int originalSneakIndex = catalog.entriesIn(CategoryCatalog.ROOT_CATEGORY).indexOf(sneak);
        assertEquals(3, originalSneakIndex);

        CategoryCatalog afterDeleteAutomation = catalog.withDeletedCategoryCascade("Automation");
        MenuItemRecord updatedSneak = keybind("Sneak Moved", "key.sneak");

        CategoryCatalog moved = afterDeleteAutomation.withAppliedAction(
            CategoryCatalog.ROOT_CATEGORY,
            originalSneakIndex,
            sneak,
            "Utility",
            updatedSneak
        );

        List<MenuItemRecord> mainEntries = moved.entriesIn(CategoryCatalog.ROOT_CATEGORY);
        assertEquals(2, mainEntries.size());
        assertTrue(mainEntries.stream().anyMatch(item -> "Utility".equals(item.label())));
        assertTrue(mainEntries.stream().anyMatch(item -> "Jump".equals(item.label())));
        assertFalse(mainEntries.stream().anyMatch(item -> item.label().startsWith("Sneak")));

        List<MenuItemRecord> utilityEntries = moved.entriesIn("Utility");
        assertEquals(1, utilityEntries.size());
        assertEquals("Sneak Moved", utilityEntries.getFirst().label());
    }

    @Test
    void removingActionHandlesIndexShiftMissingRecordAndCategoryFolderCascade() {
        MenuItemRecord jump = keybind("Jump", "key.jump");
        MenuItemRecord sneak = keybind("Sneak", "key.sneak");
        MenuItemRecord utilCmd = command("Home", "/home");

        CategoryCatalog catalog = CategoryCatalog.empty()
            .withCreatedCategory("Automation", "")
            .withCreatedCategory("Utility", "")
            .withAddedEntry(CategoryCatalog.ROOT_CATEGORY, jump)
            .withAddedEntry(CategoryCatalog.ROOT_CATEGORY, sneak)
            .withAddedEntry("Utility", utilCmd);

        int originalSneakIndex = catalog.entriesIn(CategoryCatalog.ROOT_CATEGORY).indexOf(sneak);
        CategoryCatalog afterDeleteAutomation = catalog.withDeletedCategoryCascade("Automation");

        CategoryCatalog afterRemovingSneak = afterDeleteAutomation.withRemovedAction(
            CategoryCatalog.ROOT_CATEGORY,
            originalSneakIndex,
            sneak
        );
        List<MenuItemRecord> mainAfterSneakDelete = afterRemovingSneak.entriesIn(CategoryCatalog.ROOT_CATEGORY);
        assertEquals(2, mainAfterSneakDelete.size());
        assertFalse(mainAfterSneakDelete.contains(sneak));
        assertTrue(mainAfterSneakDelete.contains(jump));

        CategoryCatalog noop = afterRemovingSneak.withRemovedAction(
            CategoryCatalog.ROOT_CATEGORY,
            originalSneakIndex,
            sneak
        );
        assertEquals(afterRemovingSneak.entriesIn(CategoryCatalog.ROOT_CATEGORY), noop.entriesIn(CategoryCatalog.ROOT_CATEGORY));

        MenuItemRecord utilityFolder = afterRemovingSneak.entriesIn(CategoryCatalog.ROOT_CATEGORY).getFirst();
        CategoryCatalog afterRemovingFolder = afterRemovingSneak.withRemovedAction(
            CategoryCatalog.ROOT_CATEGORY,
            0,
            utilityFolder
        );
        assertFalse(afterRemovingFolder.hasCategory("Utility"));
        assertEquals(List.of(jump), afterRemovingFolder.entriesIn(CategoryCatalog.ROOT_CATEGORY));
    }

    @Test
    void creatingReservedRootCategoryNameIsRejected() {
        assertThrows(
            IllegalArgumentException.class,
            () -> CategoryCatalog.empty().withCreatedCategory("main", "")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> CategoryCatalog.empty().withCreatedCategory("   ", "")
        );
    }

    private static MenuItemRecord keybind(String label, String key) {
        return new MenuItemRecord(label, "", BuiltinActionIds.KEYBIND, ActionPayload.of(Map.of("key", key)));
    }

    private static MenuItemRecord command(String label, String cmd) {
        return new MenuItemRecord(label, "", BuiltinActionIds.COMMAND, ActionPayload.of(Map.of("command", cmd)));
    }
}
