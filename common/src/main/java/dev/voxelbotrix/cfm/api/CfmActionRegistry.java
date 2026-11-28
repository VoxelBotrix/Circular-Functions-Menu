package dev.voxelbotrix.cfm.api;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class CfmActionRegistry {
    private static final Pattern ACTION_ID_PATTERN = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

    private final ConcurrentHashMap<String, CfmActionProvider> providers = new ConcurrentHashMap<>();

    public void register(CfmActionProvider provider) {
        Objects.requireNonNull(provider, "provider");
        String actionTypeId = validateActionTypeId(provider.actionTypeId());
        CfmActionProvider existing = providers.putIfAbsent(actionTypeId, provider);
        if (existing != null) {
            throw new IllegalStateException("Action provider already registered for " + actionTypeId);
        }
    }

    public boolean unregister(String actionTypeId) {
        if (actionTypeId == null || actionTypeId.isBlank()) {
            return false;
        }
        return providers.remove(actionTypeId) != null;
    }

    public Optional<CfmActionProvider> find(String actionTypeId) {
        if (actionTypeId == null || actionTypeId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(providers.get(actionTypeId));
    }

    public Set<String> registeredTypeIds() {
        return Collections.unmodifiableSet(providers.keySet());
    }

    public Collection<CfmActionProvider> providers() {
        return Collections.unmodifiableCollection(providers.values());
    }

    public static String validateActionTypeId(String actionTypeId) {
        if (actionTypeId == null || !ACTION_ID_PATTERN.matcher(actionTypeId).matches()) {
            throw new IllegalArgumentException("Invalid namespaced action type ID: " + actionTypeId);
        }
        return actionTypeId;
    }
}
