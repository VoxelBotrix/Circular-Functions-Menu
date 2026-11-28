package dev.voxelbotrix.cfm.menu;

import dev.voxelbotrix.cfm.action.ActionDispatcher;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuInteractionTest {
    @Test
    void emptyCatalogFocusesSingleAddSlotAtCenterWithEmptyOuterFrames() {
        MenuInteraction interaction = new MenuInteraction(List.of());

        assertEquals(0, interaction.entryCount());
        assertEquals(1, interaction.totalSlotCount());
        assertTrue(interaction.isFocusedAddSlot());
        assertEquals(MenuInteraction.CENTER_ROW, interaction.focusedVisibleRow());
        assertTrue(interaction.focusedEntry().isEmpty());
        assertFalse(interaction.scroll(-1));

        for (int row = 0; row < MenuInteraction.VISIBLE_ENTRY_COUNT; row++) {
            MenuInteraction.VisibleSlot slot = interaction.slotAtRow(row);
            if (row == MenuInteraction.CENTER_ROW) {
                assertEquals(MenuInteraction.VisibleSlot.Kind.ADD_ACTION, slot.kind());
            } else {
                assertEquals(MenuInteraction.VisibleSlot.Kind.EMPTY_FRAME, slot.kind());
            }
        }
    }

    @Test
    void partialListPlacesDistinctSlotsAroundCenteredFocusWithoutDuplicates() {
        MenuInteraction interaction = new MenuInteraction(entries(3));

        assertEquals(4, interaction.totalSlotCount());
        assertEquals(0, interaction.focusedIndex());
        assertEquals(MenuInteraction.VisibleSlot.Kind.ENTRY, interaction.slotAtRow(MenuInteraction.CENTER_ROW).kind());
        assertEquals(0, interaction.slotAtRow(MenuInteraction.CENTER_ROW).entryIndex());

        Set<String> seen = new HashSet<>();
        int populated = 0;
        for (int row = 0; row < MenuInteraction.VISIBLE_ENTRY_COUNT; row++) {
            MenuInteraction.VisibleSlot slot = interaction.slotAtRow(row);
            if (slot.kind() != MenuInteraction.VisibleSlot.Kind.EMPTY_FRAME) {
                populated++;
                String key = slot.kind() == MenuInteraction.VisibleSlot.Kind.ADD_ACTION
                    ? "ADD"
                    : "E:" + slot.entryIndex();
                assertTrue(seen.add(key), "Duplicate slot rendered at row " + row + ": " + key);
            }
        }
        assertEquals(4, populated);
        assertTrue(seen.contains("ADD"));
    }

    @Test
    void sevenEntriesWrapCircularlyThroughEighthAddSlotBothUpAndDown() {
        MenuInteraction interaction = new MenuInteraction(entries(7));

        assertEquals(8, interaction.totalSlotCount());
        assertEquals(0, interaction.focusedIndex());

        assertTrue(interaction.scroll(1));
        assertTrue(interaction.isFocusedAddSlot());
        assertEquals(7, interaction.focusedIndex());
        assertEquals(MenuInteraction.VisibleSlot.Kind.ADD_ACTION, interaction.slotAtRow(MenuInteraction.CENTER_ROW).kind());

        assertTrue(interaction.scroll(1));
        assertFalse(interaction.isFocusedAddSlot());
        assertEquals(6, interaction.focusedIndex());

        assertTrue(interaction.scroll(-1));
        assertTrue(interaction.isFocusedAddSlot());

        assertTrue(interaction.scroll(-1));
        assertEquals(0, interaction.focusedIndex());
        assertEquals("entry-0", interaction.focusedEntry().orElseThrow().label());
    }

    @Test
    void scrollingMovesFocusWithoutExecutingAnAction() {
        AtomicInteger executions = new AtomicInteger();
        MenuInteraction interaction = new MenuInteraction(List.of(
            new MenuEntry("first", "test", traceId -> { executions.incrementAndGet(); return ActionOutcome.SUCCESS; }),
            new MenuEntry("second", "test", traceId -> { executions.incrementAndGet(); return ActionOutcome.SUCCESS; })
        ));

        assertTrue(interaction.scroll(-1));
        assertEquals(1, interaction.focusedIndex());
        assertEquals(0, executions.get());
    }

    @Test
    void focusedEntryCanBeClaimedAndExecutedOnlyOnceAndAddSlotNeverExecutes() {
        AtomicInteger executions = new AtomicInteger();
        MenuInteraction interaction = new MenuInteraction(List.of(
            new MenuEntry("focus", "test", traceId -> { executions.incrementAndGet(); return ActionOutcome.SUCCESS; })
        ));
        ActionDispatcher dispatcher = new ActionDispatcher();

        interaction.claimFocusedEntryForExecution().ifPresent(entry -> dispatcher.execute(entry, "cfm-test-click"));
        interaction.claimFocusedEntryForExecution().ifPresent(entry -> dispatcher.execute(entry, "cfm-test-click"));
        assertEquals(1, executions.get());

        MenuInteraction addFocused = new MenuInteraction(List.of());
        assertTrue(addFocused.claimFocusedEntryForExecution().isEmpty());
    }

    private static List<MenuEntry> entries(int count) {
        List<MenuEntry> entries = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            entries.add(new MenuEntry("entry-" + index, "test", traceId -> ActionOutcome.SUCCESS));
        }
        return entries;
    }
}
