package dev.voxelbotrix.cfm.menu;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MenuFocusMemory {
    private final Map<String, SavedFocus> byCategory = new HashMap<>();

    public void remember(String category, MenuInteraction interaction) {
        if (category == null || category.isBlank() || interaction == null) {
            return;
        }
        if (interaction.isFocusedAddSlot()) {
            byCategory.put(category, new SavedFocus(null, null, interaction.focusedIndex(), true));
            return;
        }
        interaction.focusedEntry().ifPresentOrElse(
            entry -> byCategory.put(category, new SavedFocus(entry.label(), entry.actionType(), interaction.focusedIndex(), false)),
            () -> byCategory.put(category, new SavedFocus(null, null, interaction.focusedIndex(), false))
        );
    }

    public int resolveInitialIndex(String category, List<MenuEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return 0;
        }
        SavedFocus saved = category == null ? null : byCategory.get(category);
        if (saved == null) {
            return 0;
        }
        if (saved.addSlot()) {
            return entries.size();
        }
        if (saved.label() != null && saved.actionType() != null) {
            if (saved.index() >= 0 && saved.index() < entries.size()) {
                MenuEntry candidate = entries.get(saved.index());
                if (matches(candidate, saved)) {
                    return saved.index();
                }
            }
            for (int i = 0; i < entries.size(); i++) {
                if (matches(entries.get(i), saved)) {
                    return i;
                }
            }
        }
        return Math.max(0, Math.min(saved.index(), entries.size()));
    }

    private static boolean matches(MenuEntry entry, SavedFocus saved) {
        return entry.label().equals(saved.label()) && entry.actionType().equals(saved.actionType());
    }

    private record SavedFocus(String label, String actionType, int index, boolean addSlot) {
    }
}
