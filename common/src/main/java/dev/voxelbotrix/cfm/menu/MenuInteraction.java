package dev.voxelbotrix.cfm.menu;

import java.util.List;
import java.util.Optional;

public final class MenuInteraction {
    public static final int VISIBLE_ENTRY_COUNT = 7;
    public static final int CENTER_ROW = VISIBLE_ENTRY_COUNT / 2;

    private final List<MenuEntry> entries;
    private int focusedIndex;
    private boolean executionClaimed;

    public MenuInteraction(List<MenuEntry> entries) {
        this(entries, 0);
    }

    public MenuInteraction(List<MenuEntry> entries, int initialFocusedIndex) {
        this.entries = List.copyOf(entries);
        this.focusedIndex = Math.max(0, Math.min(initialFocusedIndex, this.entries.size()));
    }

    public int entryCount() {
        return entries.size();
    }

    public int totalSlotCount() {
        return entries.size() + 1;
    }

    public int focusedIndex() {
        return focusedIndex;
    }

    public int focusedVisibleRow() {
        return CENTER_ROW;
    }

    public boolean isFocusedAddSlot() {
        return focusedIndex == entries.size();
    }

    public VisibleSlot slotAtRow(int row) {
        if (row < 0 || row >= VISIBLE_ENTRY_COUNT) {
            throw new IndexOutOfBoundsException("Row out of range: " + row);
        }
        int total = totalSlotCount();
        int delta = row - CENTER_ROW;
        int slotsBefore;
        int slotsAfter;
        if (total >= VISIBLE_ENTRY_COUNT) {
            slotsBefore = CENTER_ROW;
            slotsAfter = VISIBLE_ENTRY_COUNT - 1 - CENTER_ROW;
        } else {
            slotsBefore = (total - 1) / 2;
            slotsAfter = total - 1 - slotsBefore;
        }
        if (delta < -slotsBefore || delta > slotsAfter) {
            return VisibleSlot.emptyFrame();
        }
        int virtualIndex = Math.floorMod(focusedIndex + delta, total);
        if (virtualIndex == entries.size()) {
            return VisibleSlot.addAction();
        }
        return VisibleSlot.entry(virtualIndex, entries.get(virtualIndex));
    }

    public boolean scroll(double wheelDelta) {
        int total = totalSlotCount();
        if (total <= 1 || wheelDelta == 0) {
            return false;
        }
        int direction = wheelDelta > 0 ? -1 : 1;
        focusedIndex = Math.floorMod(focusedIndex + direction, total);
        return true;
    }

    public Optional<MenuEntry> focusedEntry() {
        if (focusedIndex < 0 || focusedIndex >= entries.size()) {
            return Optional.empty();
        }
        return Optional.of(entries.get(focusedIndex));
    }

    public Optional<MenuEntry> claimFocusedEntryForExecution() {
        if (executionClaimed) {
            return Optional.empty();
        }
        Optional<MenuEntry> focused = focusedEntry();
        if (focused.isPresent()) {
            executionClaimed = true;
        }
        return focused;
    }

    public record VisibleSlot(Kind kind, int entryIndex, MenuEntry entry) {
        public enum Kind {
            EMPTY_FRAME,
            ADD_ACTION,
            ENTRY
        }

        public static VisibleSlot emptyFrame() {
            return new VisibleSlot(Kind.EMPTY_FRAME, -1, null);
        }

        public static VisibleSlot addAction() {
            return new VisibleSlot(Kind.ADD_ACTION, -1, null);
        }

        public static VisibleSlot entry(int entryIndex, MenuEntry entry) {
            return new VisibleSlot(Kind.ENTRY, entryIndex, entry);
        }
    }
}
