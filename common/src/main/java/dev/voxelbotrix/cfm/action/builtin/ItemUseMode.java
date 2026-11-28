package dev.voxelbotrix.cfm.action.builtin;

import java.util.Locale;

public enum ItemUseMode {
    DEFAULT("default", "cfm.editor.item_mode.default", "cfm.editor.item_mode.default.desc"),
    ONLY_TAKE("only_take", "cfm.editor.item_mode.only_take", "cfm.editor.item_mode.only_take.desc"),
    ONLY_USE("only_use", "cfm.editor.item_mode.only_use", "cfm.editor.item_mode.only_use.desc");

    private final String id;
    private final String labelKey;
    private final String descriptionKey;

    ItemUseMode(String id, String labelKey, String descriptionKey) {
        this.id = id;
        this.labelKey = labelKey;
        this.descriptionKey = descriptionKey;
    }

    public String id() {
        return id;
    }

    public String labelKey() {
        return labelKey;
    }

    public String descriptionKey() {
        return descriptionKey;
    }

    public ItemUseMode next() {
        ItemUseMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static ItemUseMode fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ItemUseMode mode : values()) {
            if (mode.id.equals(normalized)) {
                return mode;
            }
        }
        return DEFAULT;
    }

    public static boolean isValidId(String raw) {
        if (raw == null || raw.isBlank()) {
            return true;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ItemUseMode mode : values()) {
            if (mode.id.equals(normalized)) {
                return true;
            }
        }
        return false;
    }
}
