package dev.voxelbotrix.cfm.menu;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class CfmNotice {
    public enum Category {
        INFO,
        GAMEPLAY,
        ERROR
    }

    public record FormattedNotice(Category category, Component message) {
    }

    private CfmNotice() {
    }

    public static Category classify(String code) {
        if (code == null || code.isBlank()) {
            return Category.ERROR;
        }
        return switch (code) {
            case "CFM_COMMAND_COPIED" -> Category.INFO;
            case "CFM_ITEM_ON_COOLDOWN",
                "CFM_ITEM_NOT_IN_INVENTORY",
                "CFM_ITEM_UNREGISTERED",
                "CFM_ITEM_USE_UNAVAILABLE",
                "CFM_KEYBIND_NOT_FOUND",
                "CFM_KEYBIND_MISSING",
                "CFM_KEYBIND_UNAVAILABLE",
                "CFM_COMMAND_EMPTY",
                "CFM_COMMAND_UNAVAILABLE",
                "CFM_CATEGORY_MISSING",
                "CFM_PROVIDER_UNAVAILABLE",
                "CFM_ACTION_UNAVAILABLE",
                "CFM_PLAYER_UNAVAILABLE",
                "CFM_CONNECTION_UNAVAILABLE",
                "CFM_GAME_MODE_UNAVAILABLE",
                "CFM_INVENTORY_MENU_UNAVAILABLE",
                "CFM_ACTION_CATALOG_UNAVAILABLE" -> Category.GAMEPLAY;
            default -> Category.ERROR;
        };
    }

    public static FormattedNotice format(String code, String traceId) {
        String safeCode = code == null || code.isBlank() ? "CFM_ACTION_EXECUTION_FAILED" : code.trim();
        Category category = classify(safeCode);
        if (category == Category.INFO) {
            MutableComponent text = Component.translatable(translationKeyFor(safeCode)).withColor(CfmTheme.TEXT_SUCCESS);
            return new FormattedNotice(category, text);
        }
        if (category == Category.GAMEPLAY) {
            MutableComponent text = Component.translatable(translationKeyFor(safeCode)).withColor(CfmTheme.TEXT_WARN);
            return new FormattedNotice(category, text);
        }

        String safeTrace = traceId == null ? "" : traceId.trim();
        String key = translationKeyFor(safeCode);
        MutableComponent body = Component.translatable(key);
        MutableComponent formatted = safeTrace.isBlank()
            ? Component.translatable("cfm.notice.error_format_no_trace", body, safeCode)
            : Component.translatable("cfm.notice.error_format", body, safeCode, safeTrace);
        return new FormattedNotice(Category.ERROR, formatted.withColor(CfmTheme.TEXT_ERROR));
    }

    public static String translationKeyFor(String code) {
        if (code == null || code.isBlank()) {
            return "cfm.notice.error.action_failed";
        }
        return switch (code) {
            case "CFM_COMMAND_COPIED" -> "cfm.feedback.command_copied";
            case "CFM_ITEM_ON_COOLDOWN" -> "cfm.notice.gameplay.item_cooldown";
            case "CFM_ITEM_NOT_IN_INVENTORY" -> "cfm.notice.gameplay.item_missing";
            case "CFM_ITEM_UNREGISTERED" -> "cfm.notice.gameplay.item_unregistered";
            case "CFM_KEYBIND_NOT_FOUND", "CFM_KEYBIND_MISSING", "CFM_KEYBIND_UNAVAILABLE" -> "cfm.notice.gameplay.keybind_missing";
            case "CFM_COMMAND_EMPTY", "CFM_COMMAND_UNAVAILABLE" -> "cfm.notice.gameplay.command_unavailable";
            case "CFM_CATEGORY_MISSING" -> "cfm.notice.gameplay.category_missing";
            case "CFM_PROVIDER_UNAVAILABLE" -> "cfm.notice.gameplay.provider_missing";
            case "CFM_ACTION_CATALOG_UNAVAILABLE" -> "cfm.notice.gameplay.catalog_loading";
            case "CFM_PLAYER_UNAVAILABLE", "CFM_CONNECTION_UNAVAILABLE", "CFM_GAME_MODE_UNAVAILABLE", "CFM_INVENTORY_MENU_UNAVAILABLE" ->
                "cfm.notice.gameplay.context_unavailable";
            case "CFM_ACTION_UNAVAILABLE", "CFM_ITEM_USE_UNAVAILABLE" -> "cfm.notice.gameplay.action_unavailable";
            case "CFM_SAVE_FAILED" -> "cfm.notice.error.save_failed";
            case "CFM_PROFILE_SAVE_FAILED" -> "cfm.notice.error.profile_save_failed";
            case "CFM_PROFILE_LOAD_FAILED" -> "cfm.notice.error.profile_load_failed";
            case "CFM_PROFILE_DELETE_FAILED" -> "cfm.notice.error.profile_delete_failed";
            case "CFM_SETTINGS_SAVE_FAILED" -> "cfm.notice.error.settings_save_failed";
            case "CFM_PROVIDER_ERROR" -> "cfm.notice.error.provider_failed";
            default -> "cfm.notice.error.action_failed";
        };
    }
}
