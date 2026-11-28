package dev.voxelbotrix.cfm.config;

import de.marhali.json5.Json5Element;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionPayload;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class CategoryCatalog {
    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String ROOT_CATEGORY = "main";

    private final int schemaVersion;
    private final Map<String, List<MenuItemRecord>> categories;
    private final Map<String, Json5Element> unknownTopLevel;

    public CategoryCatalog(
        int schemaVersion,
        Map<String, List<MenuItemRecord>> categories,
        Map<String, Json5Element> unknownTopLevel
    ) {
        this.schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
        Map<String, List<MenuItemRecord>> normalized = new LinkedHashMap<>();
        normalized.put(ROOT_CATEGORY, List.of());
        if (categories != null) {
            for (Map.Entry<String, List<MenuItemRecord>> entry : categories.entrySet()) {
                String name = entry.getKey() == null ? "" : entry.getKey().trim();
                if (!name.isBlank()) {
                    normalized.put(name, List.copyOf(entry.getValue() == null ? List.of() : entry.getValue()));
                }
            }
        }
        this.categories = Collections.unmodifiableMap(normalized);
        this.unknownTopLevel = unknownTopLevel == null || unknownTopLevel.isEmpty()
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(unknownTopLevel));
    }

    public static CategoryCatalog empty() {
        return new CategoryCatalog(CURRENT_SCHEMA_VERSION, Map.of(ROOT_CATEGORY, List.of()), Map.of());
    }

    public static CategoryCatalog ofMain(List<MenuItemRecord> mainEntries) {
        return new CategoryCatalog(CURRENT_SCHEMA_VERSION, Map.of(ROOT_CATEGORY, List.copyOf(mainEntries)), Map.of());
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public Map<String, List<MenuItemRecord>> categories() {
        return categories;
    }

    public Set<String> categoryNames() {
        return categories.keySet();
    }

    public List<String> customCategoryNames() {
        List<String> result = new ArrayList<>();
        for (String name : categories.keySet()) {
            if (!ROOT_CATEGORY.equals(name)) {
                result.add(name);
            }
        }
        return List.copyOf(result);
    }

    public boolean hasCategory(String categoryName) {
        return categoryName != null && categories.containsKey(categoryName);
    }

    public boolean hasCategoryIgnoreCase(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return false;
        }
        String target = categoryName.trim().toLowerCase(Locale.ROOT);
        for (String existing : categories.keySet()) {
            if (existing.toLowerCase(Locale.ROOT).equals(target)) {
                return true;
            }
        }
        return false;
    }

    public List<MenuItemRecord> entriesIn(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return categories.getOrDefault(ROOT_CATEGORY, List.of());
        }
        return categories.getOrDefault(categoryName, List.of());
    }

    public Map<String, Json5Element> unknownTopLevel() {
        return unknownTopLevel;
    }

    public CategoryCatalog withCategory(String categoryName, List<MenuItemRecord> entries) {
        Objects.requireNonNull(categoryName, "categoryName");
        String trimmed = categoryName.trim();
        if (trimmed.isBlank()) {
            throw new IllegalArgumentException("Category name must not be blank");
        }
        Map<String, List<MenuItemRecord>> next = new LinkedHashMap<>(categories);
        next.put(trimmed, List.copyOf(entries == null ? List.of() : entries));
        return new CategoryCatalog(schemaVersion, next, unknownTopLevel);
    }

    public CategoryCatalog withoutCategory(String categoryName) {
        if (categoryName == null || ROOT_CATEGORY.equals(categoryName)) {
            return this;
        }
        Map<String, List<MenuItemRecord>> next = new LinkedHashMap<>(categories);
        next.remove(categoryName);
        return new CategoryCatalog(schemaVersion, next, unknownTopLevel);
    }

    public CategoryCatalog withCreatedCategory(String categoryName, String iconId) {
        Objects.requireNonNull(categoryName, "categoryName");
        String trimmed = categoryName.trim();
        if (trimmed.isBlank() || ROOT_CATEGORY.equalsIgnoreCase(trimmed)) {
            throw new IllegalArgumentException("Invalid category name: " + categoryName);
        }
        String trimmedIcon = iconId == null ? "" : iconId.trim();
        Map<String, List<MenuItemRecord>> next = new LinkedHashMap<>(categories);
        next.putIfAbsent(trimmed, List.of());

        List<MenuItemRecord> rootEntries = new ArrayList<>(next.getOrDefault(ROOT_CATEGORY, List.of()));
        boolean hasFolderLink = rootEntries.stream().anyMatch(record -> isLinkToCategory(record, trimmed));
        if (!hasFolderLink) {
            rootEntries.add(new MenuItemRecord(
                trimmed,
                trimmedIcon,
                BuiltinActionIds.CATEGORY,
                ActionPayload.of(Map.of("category", trimmed))
            ));
            next.put(ROOT_CATEGORY, List.copyOf(rootEntries));
        }
        return new CategoryCatalog(schemaVersion, next, unknownTopLevel);
    }

    public CategoryCatalog withDeletedCategoryCascade(String categoryName) {
        if (categoryName == null || categoryName.isBlank() || ROOT_CATEGORY.equals(categoryName)) {
            return this;
        }
        Map<String, List<MenuItemRecord>> next = new LinkedHashMap<>();
        for (Map.Entry<String, List<MenuItemRecord>> entry : categories.entrySet()) {
            String key = entry.getKey();
            if (categoryName.equals(key)) {
                continue;
            }
            List<MenuItemRecord> filtered = entry.getValue().stream()
                .filter(record -> !isLinkToCategory(record, categoryName))
                .toList();
            next.put(key, filtered);
        }
        return new CategoryCatalog(schemaVersion, next, unknownTopLevel);
    }

    public CategoryCatalog withAppliedAction(
        String originalCategory,
        int originalIndex,
        MenuItemRecord originalRecord,
        String targetCategory,
        MenuItemRecord updatedRecord
    ) {
        Objects.requireNonNull(updatedRecord, "updatedRecord");
        String normalizedOrigin = normalizeCategoryName(originalCategory);
        String normalizedTarget = normalizeCategoryName(targetCategory);

        CategoryCatalog working = this;
        if (!ROOT_CATEGORY.equals(normalizedTarget) && !working.hasCategory(normalizedTarget)) {
            working = working.withCreatedCategory(normalizedTarget, "");
        }

        if (originalIndex < 0 && originalRecord == null) {
            return working.withAddedEntry(normalizedTarget, updatedRecord);
        }

        List<MenuItemRecord> originEntries = new ArrayList<>(working.entriesIn(normalizedOrigin));
        int resolvedIndex = resolveRecordIndex(originEntries, originalIndex, originalRecord);

        if (normalizedOrigin.equals(normalizedTarget)) {
            if (resolvedIndex >= 0 && resolvedIndex < originEntries.size()) {
                originEntries.set(resolvedIndex, updatedRecord);
            } else {
                originEntries.add(updatedRecord);
            }
            return working.withCategory(normalizedOrigin, originEntries);
        }

        if (resolvedIndex >= 0 && resolvedIndex < originEntries.size()) {
            originEntries.remove(resolvedIndex);
            working = working.withCategory(normalizedOrigin, originEntries);
        }
        return working.withAddedEntry(normalizedTarget, updatedRecord);
    }

    public CategoryCatalog withRemovedAction(
        String originalCategory,
        int originalIndex,
        MenuItemRecord originalRecord
    ) {
        String normalizedOrigin = normalizeCategoryName(originalCategory);
        List<MenuItemRecord> originEntries = new ArrayList<>(entriesIn(normalizedOrigin));
        int resolvedIndex = resolveRecordIndex(originEntries, originalIndex, originalRecord);
        if (resolvedIndex < 0 || resolvedIndex >= originEntries.size()) {
            return this;
        }
        MenuItemRecord removed = originEntries.get(resolvedIndex);
        if (BuiltinActionIds.CATEGORY.equals(removed.actionType())) {
            String targetCategory = removed.payload().getString("category").orElse("").trim();
            if (!targetCategory.isBlank() && hasCategory(targetCategory)) {
                return withDeletedCategoryCascade(targetCategory);
            }
        }
        originEntries.remove(resolvedIndex);
        return withCategory(normalizedOrigin, originEntries);
    }

    public CategoryCatalog withAddedEntry(String categoryName, MenuItemRecord record) {
        List<MenuItemRecord> updated = new ArrayList<>(entriesIn(categoryName));
        updated.add(Objects.requireNonNull(record, "record"));
        return withCategory(categoryName, updated);
    }

    public int totalEntryCount() {
        int total = 0;
        for (List<MenuItemRecord> list : categories.values()) {
            total += list.size();
        }
        return total;
    }

    private static String normalizeCategoryName(String categoryName) {
        return categoryName == null || categoryName.isBlank() ? ROOT_CATEGORY : categoryName.trim();
    }

    private static boolean isLinkToCategory(MenuItemRecord record, String categoryName) {
        return record != null
            && BuiltinActionIds.CATEGORY.equals(record.actionType())
            && categoryName.equals(record.payload().getString("category").orElse(""));
    }

    private static int resolveRecordIndex(List<MenuItemRecord> entries, int hintIndex, MenuItemRecord expected) {
        if (hintIndex >= 0 && hintIndex < entries.size()) {
            if (expected == null || expected.equals(entries.get(hintIndex))) {
                return hintIndex;
            }
        }
        if (expected != null) {
            return entries.indexOf(expected);
        }
        return -1;
    }
}
