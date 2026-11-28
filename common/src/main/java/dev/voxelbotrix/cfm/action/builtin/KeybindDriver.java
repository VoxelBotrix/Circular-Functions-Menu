package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

public final class KeybindDriver {
    private final Map<KeyMapping, Integer> pendingReleases = new LinkedHashMap<>();
    private final Set<KeyMapping> toggledKeys = new LinkedHashSet<>();
    private final Consumer<KeyMapping> clickIncrementer;

    public KeybindDriver() {
        this(KeybindDriver::incrementClickCount);
    }

    KeybindDriver(Consumer<KeyMapping> clickIncrementer) {
        this.clickIncrementer = Objects.requireNonNull(clickIncrementer, "clickIncrementer");
    }

    public void fireKey(KeyMapping mapping) {
        Objects.requireNonNull(mapping, "mapping");
        toggledKeys.remove(mapping);
        activate(mapping, true, true);
        pendingReleases.put(mapping, 1);
    }

    public boolean toggleKey(KeyMapping mapping) {
        Objects.requireNonNull(mapping, "mapping");
        pendingReleases.remove(mapping);
        if (toggledKeys.remove(mapping)) {
            activate(mapping, false, false);
            return false;
        }
        toggledKeys.add(mapping);
        activate(mapping, true, true);
        return true;
    }

    public void onClientTick() {
        Iterator<Map.Entry<KeyMapping, Integer>> iterator = pendingReleases.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<KeyMapping, Integer> entry = iterator.next();
            int remaining = entry.getValue();
            if (remaining <= 0) {
                activate(entry.getKey(), false, false);
                iterator.remove();
            } else {
                entry.setValue(remaining - 1);
            }
        }
    }

    public void releaseAll() {
        for (KeyMapping mapping : pendingReleases.keySet()) {
            activate(mapping, false, false);
        }
        pendingReleases.clear();
        for (KeyMapping mapping : toggledKeys) {
            activate(mapping, false, false);
        }
        toggledKeys.clear();
    }

    public boolean isToggled(KeyMapping mapping) {
        return toggledKeys.contains(mapping);
    }

    private void activate(KeyMapping mapping, boolean pressed, boolean sendClick) {
        mapping.setDown(pressed);
        if (sendClick && pressed) {
            clickIncrementer.accept(mapping);
        }
    }

    private static void incrementClickCount(KeyMapping mapping) {
        if (mapping instanceof KeyMappingAccessor accessor) {
            accessor.cfm$setClickCount(accessor.cfm$getClickCount() + 1);
        }
    }
}
