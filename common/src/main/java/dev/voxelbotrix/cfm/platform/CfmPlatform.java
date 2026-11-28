package dev.voxelbotrix.cfm.platform;

import dev.voxelbotrix.cfm.logging.CfmLog;

import java.util.Objects;
import java.util.ServiceLoader;

public final class CfmPlatform {
    private static volatile PlatformServices services;

    private CfmPlatform() {
    }

    public static PlatformServices services() {
        PlatformServices current = services;
        if (current != null) {
            return current;
        }
        synchronized (CfmPlatform.class) {
            if (services == null) {
                services = load();
            }
            return services;
        }
    }

    public static void installForTesting(PlatformServices override) {
        services = Objects.requireNonNull(override, "override");
    }

    public static void resetForTesting() {
        services = null;
    }

    private static PlatformServices load() {
        PlatformServices loaded = ServiceLoader.load(PlatformServices.class)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException(
                "No PlatformServices implementation found via ServiceLoader for " + PlatformServices.class.getName()
            ));
        CfmLog.LOGGER.debug(
            "event=platform.loaded module=platform class=CfmPlatform method=load loader={} status=success",
            loaded.loaderName()
        );
        return loaded;
    }
}
