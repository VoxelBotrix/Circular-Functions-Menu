package dev.voxelbotrix.cfm.api;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class ActionPayload {
    private static final ActionPayload EMPTY = new ActionPayload(Map.of());

    private final Map<String, Object> fields;

    private ActionPayload(Map<String, Object> fields) {
        this.fields = fields;
    }

    public static ActionPayload empty() {
        return EMPTY;
    }

    public static ActionPayload of(Map<String, ?> rawFields) {
        Objects.requireNonNull(rawFields, "rawFields");
        if (rawFields.isEmpty()) {
            return EMPTY;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : rawFields.entrySet()) {
            String key = Objects.requireNonNull(entry.getKey(), "payload key");
            if (entry.getValue() != null) {
                copy.put(key, entry.getValue());
            }
        }
        return new ActionPayload(Collections.unmodifiableMap(copy));
    }

    public Map<String, Object> fields() {
        return fields;
    }

    public boolean isEmpty() {
        return fields.isEmpty();
    }

    public Optional<String> getString(String key) {
        Object value = fields.get(key);
        return value instanceof String text ? Optional.of(text) : Optional.empty();
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        Object value = fields.get(key);
        return value instanceof Boolean flag ? flag : defaultValue;
    }

    public Optional<Number> getNumber(String key) {
        Object value = fields.get(key);
        return value instanceof Number number ? Optional.of(number) : Optional.empty();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof ActionPayload payload && fields.equals(payload.fields);
    }

    @Override
    public int hashCode() {
        return fields.hashCode();
    }

    @Override
    public String toString() {
        return "ActionPayload" + fields;
    }
}
