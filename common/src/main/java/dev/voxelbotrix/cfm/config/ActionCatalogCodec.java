package dev.voxelbotrix.cfm.config;

import de.marhali.json5.Json5;
import de.marhali.json5.Json5Array;
import de.marhali.json5.Json5Element;
import de.marhali.json5.Json5Object;
import de.marhali.json5.Json5Primitive;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.action.builtin.BuiltinActionProviders;
import dev.voxelbotrix.cfm.action.builtin.ItemUseMode;
import dev.voxelbotrix.cfm.api.ActionPayload;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ActionCatalogCodec {
    private static final Set<String> RESERVED_TOP_LEVEL = Set.of("schemaVersion", "actions", "categories");
    private static final Set<String> RESERVED_ENTRY_KEYS = Set.of("type", "label", "icon");

    private static final Json5 JSON5 = Json5.builder(builder -> builder
        .quoteless()
        .quoteSingle()
        .parseComments()
        .writeComments()
        .prettyPrinting()
        .indentFactor(2)
        .trailingComma()
        .insertFinalNewline()
        .build()
    );

    private ActionCatalogCodec() {
    }

    public static CategoryCatalog parse(String source) {
        Json5Element root = JSON5.parse(source);
        if (root == null || !root.isJson5Object()) {
            throw new IllegalArgumentException("Action catalog root must be an object");
        }

        Json5Object rootObject = root.getAsJson5Object();
        int schemaVersion = CategoryCatalog.CURRENT_SCHEMA_VERSION;
        Json5Element versionElement = rootObject.get("schemaVersion");
        if (versionElement != null && versionElement.isJson5Primitive() && versionElement.getAsJson5Primitive().isNumber()) {
            schemaVersion = versionElement.getAsJson5Primitive().getAsInt();
        }

        Json5Element actionsElement = rootObject.get("actions");
        if (actionsElement == null || !actionsElement.isJson5Array()) {
            throw new IllegalArgumentException("Action catalog must contain an actions array");
        }

        Map<String, List<MenuItemRecord>> categories = new LinkedHashMap<>();
        categories.put(CategoryCatalog.ROOT_CATEGORY, parseEntryArray(actionsElement.getAsJson5Array(), CategoryCatalog.ROOT_CATEGORY));

        Json5Element categoriesElement = rootObject.get("categories");
        if (categoriesElement != null) {
            if (!categoriesElement.isJson5Object()) {
                throw new IllegalArgumentException("Action catalog categories must be an object");
            }
            for (Map.Entry<String, Json5Element> entry : categoriesElement.getAsJson5Object().entrySet()) {
                String categoryName = entry.getKey() == null ? "" : entry.getKey().trim();
                if (categoryName.isBlank() || CategoryCatalog.ROOT_CATEGORY.equals(categoryName)) {
                    continue;
                }
                if (!entry.getValue().isJson5Array()) {
                    throw new IllegalArgumentException("Category '" + categoryName + "' must be an array");
                }
                categories.put(categoryName, parseEntryArray(entry.getValue().getAsJson5Array(), categoryName));
            }
        }

        Map<String, Json5Element> unknownTopLevel = new LinkedHashMap<>();
        for (Map.Entry<String, Json5Element> entry : rootObject.entrySet()) {
            if (!RESERVED_TOP_LEVEL.contains(entry.getKey())) {
                unknownTopLevel.put(entry.getKey(), entry.getValue());
            }
        }

        return new CategoryCatalog(schemaVersion, categories, unknownTopLevel);
    }

    public static String serialize(CategoryCatalog catalog) throws IOException {
        Json5Object root = new Json5Object();
        root.addProperty("schemaVersion", catalog.schemaVersion());
        root.add("actions", serializeEntryArray(catalog.entriesIn(CategoryCatalog.ROOT_CATEGORY)));

        Json5Object extraCategories = new Json5Object();
        for (Map.Entry<String, List<MenuItemRecord>> entry : catalog.categories().entrySet()) {
            if (!CategoryCatalog.ROOT_CATEGORY.equals(entry.getKey())) {
                extraCategories.add(entry.getKey(), serializeEntryArray(entry.getValue()));
            }
        }
        if (!extraCategories.keySet().isEmpty()) {
            root.add("categories", extraCategories);
        }

        for (Map.Entry<String, Json5Element> unknown : catalog.unknownTopLevel().entrySet()) {
            if (!RESERVED_TOP_LEVEL.contains(unknown.getKey())) {
                root.add(unknown.getKey(), unknown.getValue());
            }
        }

        return JSON5.serialize(root);
    }

    private static List<MenuItemRecord> parseEntryArray(Json5Array array, String categoryName) {
        List<MenuItemRecord> records = new ArrayList<>(array.size());
        for (int index = 0; index < array.size(); index++) {
            records.add(parseEntry(array.get(index), categoryName, index));
        }
        return List.copyOf(records);
    }

    private static MenuItemRecord parseEntry(Json5Element element, String categoryName, int index) {
        if (element == null || !element.isJson5Object()) {
            throw invalidEntry(categoryName, index, "entry must be an object");
        }
        Json5Object object = element.getAsJson5Object();
        String type = requiredString(object, "type", categoryName, index);
        String label = requiredString(object, "label", categoryName, index);
        if (label.isBlank()) {
            throw invalidEntry(categoryName, index, "label must not be blank");
        }
        String icon = optionalString(object, "icon", categoryName, index);

        Map<String, Object> payloadFields = new LinkedHashMap<>();
        for (Map.Entry<String, Json5Element> member : object.entrySet()) {
            if (!RESERVED_ENTRY_KEYS.contains(member.getKey())) {
                payloadFields.put(member.getKey(), fromJson5(member.getValue()));
            }
        }
        ActionPayload payload = ActionPayload.of(payloadFields);
        validateBuiltinPayload(type, payload, categoryName, index);
        return new MenuItemRecord(label, icon, type, payload);
    }

    private static void validateBuiltinPayload(String type, ActionPayload payload, String categoryName, int index) {
        switch (type) {
            case BuiltinActionIds.ITEM_USE -> {
                String item = payload.getString("item").orElse("");
                if (item.isBlank()) {
                    throw invalidEntry(categoryName, index, "missing string member item");
                }
                if (BuiltinActionProviders.resolveItem(item) == Items.AIR) {
                    throw invalidEntry(categoryName, index, "item identifier is not registered");
                }
                String itemMode = payload.getString("itemMode").orElse("");
                if (!ItemUseMode.isValidId(itemMode)) {
                    throw invalidEntry(categoryName, index, "invalid itemMode: " + itemMode);
                }
            }
            case BuiltinActionIds.KEYBIND -> {
                String key = payload.getString("key").orElse("");
                if (key.isBlank()) {
                    throw invalidEntry(categoryName, index, "missing string member key");
                }
            }
            case BuiltinActionIds.COMMAND -> {
                String command = payload.getString("command").orElse("");
                if (command.isBlank()) {
                    throw invalidEntry(categoryName, index, "missing string member command");
                }
            }
            case BuiltinActionIds.CATEGORY -> {
                String target = payload.getString("category").orElse("");
                if (target.isBlank()) {
                    throw invalidEntry(categoryName, index, "missing string member category");
                }
            }
            default -> {
                // Unknown or external provider actions are preserved without rejection.
            }
        }
    }

    private static Json5Array serializeEntryArray(List<MenuItemRecord> records) {
        Json5Array array = new Json5Array();
        for (MenuItemRecord record : records) {
            Json5Object object = new Json5Object();
            object.addProperty("type", record.actionType());
            object.addProperty("label", record.label());
            if (!record.icon().isBlank()) {
                object.addProperty("icon", record.icon());
            }
            for (Map.Entry<String, Object> field : record.payload().fields().entrySet()) {
                if (!RESERVED_ENTRY_KEYS.contains(field.getKey())) {
                    object.add(field.getKey(), toJson5(field.getValue()));
                }
            }
            array.add(object);
        }
        return array;
    }

    private static Object fromJson5(Json5Element element) {
        if (element == null || element.isJson5Null()) {
            return null;
        }
        if (element.isJson5Primitive()) {
            Json5Primitive primitive = element.getAsJson5Primitive();
            if (primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            if (primitive.isNumber()) {
                return primitive.getAsNumber();
            }
            return primitive.getAsString();
        }
        if (element.isJson5Object()) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<String, Json5Element> entry : element.getAsJson5Object().entrySet()) {
                map.put(entry.getKey(), fromJson5(entry.getValue()));
            }
            return map;
        }
        if (element.isJson5Array()) {
            Json5Array array = element.getAsJson5Array();
            List<Object> list = new ArrayList<>(array.size());
            for (int index = 0; index < array.size(); index++) {
                list.add(fromJson5(array.get(index)));
            }
            return list;
        }
        return element.toString();
    }

    private static Json5Element toJson5(Object value) {
        if (value instanceof Json5Element json5Element) {
            return json5Element;
        }
        if (value instanceof Boolean flag) {
            return Json5Primitive.fromBoolean(flag);
        }
        if (value instanceof Number number) {
            return Json5Primitive.fromNumber(number);
        }
        if (value instanceof String text) {
            return Json5Primitive.fromString(text);
        }
        if (value instanceof Map<?, ?> rawMap) {
            Json5Object object = new Json5Object();
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    object.add(entry.getKey().toString(), toJson5(entry.getValue()));
                }
            }
            return object;
        }
        if (value instanceof List<?> rawList) {
            Json5Array array = new Json5Array();
            for (Object item : rawList) {
                if (item != null) {
                    array.add(toJson5(item));
                }
            }
            return array;
        }
        return Json5Primitive.fromString(String.valueOf(value));
    }

    private static String requiredString(Json5Object object, String name, String categoryName, int index) {
        Json5Element element = object.get(name);
        if (element == null || !element.isJson5Primitive()) {
            throw invalidEntry(categoryName, index, "missing string member " + name);
        }
        Json5Primitive primitive = element.getAsJson5Primitive();
        if (!primitive.isString()) {
            throw invalidEntry(categoryName, index, "member " + name + " must be a string");
        }
        return primitive.getAsString();
    }

    private static String optionalString(Json5Object object, String name, String categoryName, int index) {
        Json5Element element = object.get(name);
        if (element == null || element.isJson5Null()) {
            return "";
        }
        if (!element.isJson5Primitive() || !element.getAsJson5Primitive().isString()) {
            throw invalidEntry(categoryName, index, "member " + name + " must be a string");
        }
        return element.getAsJson5Primitive().getAsString();
    }

    private static IllegalArgumentException invalidEntry(String categoryName, int index, String reason) {
        return new IllegalArgumentException("Action catalog category '" + categoryName + "' entry " + index + ": " + reason);
    }
}
