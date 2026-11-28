package dev.voxelbotrix.cfm.api;

import java.util.Optional;
import java.util.Set;

public final class CfmActionApi {
    private static final CfmActionRegistry GLOBAL_REGISTRY = new CfmActionRegistry();

    private CfmActionApi() {
    }

    public static CfmActionRegistry registry() {
        return GLOBAL_REGISTRY;
    }

    public static void registerProvider(CfmActionProvider provider) {
        GLOBAL_REGISTRY.register(provider);
    }

    public static boolean unregisterProvider(String actionTypeId) {
        return GLOBAL_REGISTRY.unregister(actionTypeId);
    }

    public static Optional<CfmActionProvider> findProvider(String actionTypeId) {
        return GLOBAL_REGISTRY.find(actionTypeId);
    }

    public static Set<String> registeredActionTypes() {
        return GLOBAL_REGISTRY.registeredTypeIds();
    }
}
