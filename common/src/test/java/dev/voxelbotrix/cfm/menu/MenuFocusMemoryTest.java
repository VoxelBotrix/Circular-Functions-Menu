package dev.voxelbotrix.cfm.menu;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MenuFocusMemoryTest {
    @Test
    void remembersFocusedEntryPerCategoryAndRestoresAfterReopen() {
        MenuFocusMemory memory = new MenuFocusMemory();
        List<MenuEntry> entries = List.of(
            entry("Jump"),
            entry("Sneak"),
            entry("Sprint"),
            entry("Swap Hands"),
            entry("Drop Item")
        );

        MenuInteraction interaction = new MenuInteraction(entries);
        interaction.scroll(-1);
        interaction.scroll(-1);
        interaction.scroll(-1);
        assertEquals(3, interaction.focusedIndex());
        assertEquals("Swap Hands", interaction.focusedEntry().orElseThrow().label());

        memory.remember("main", interaction);
        assertEquals(3, memory.resolveInitialIndex("main", entries));
        assertEquals(0, memory.resolveInitialIndex("other", entries));
    }

    @Test
    void remembersAddSlotAndFollowsMovedEntriesOrClampsDeletions() {
        MenuFocusMemory memory = new MenuFocusMemory();
        List<MenuEntry> entries = List.of(entry("Jump"), entry("Swap Hands"), entry("Drop Item"));

        MenuInteraction onAddSlot = new MenuInteraction(entries, entries.size());
        memory.remember("main", onAddSlot);
        assertEquals(entries.size(), memory.resolveInitialIndex("main", entries));

        MenuInteraction onSwap = new MenuInteraction(entries, 1);
        memory.remember("main", onSwap);
        List<MenuEntry> reordered = List.of(entry("Drop Item"), entry("Jump"), entry("Swap Hands"));
        assertEquals(2, memory.resolveInitialIndex("main", reordered));

        List<MenuEntry> shrunk = List.of(entry("Only One"));
        assertEquals(1, memory.resolveInitialIndex("main", shrunk));
    }

    private static MenuEntry entry(String label) {
        return new MenuEntry(label, "cfm:keybind", traceId -> ActionOutcome.SUCCESS);
    }
}
