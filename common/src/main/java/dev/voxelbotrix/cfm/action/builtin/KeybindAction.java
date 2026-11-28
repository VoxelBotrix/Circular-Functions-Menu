package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.MenuAction;
import dev.voxelbotrix.cfm.logging.CfmLog;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.Objects;

public final class KeybindAction implements MenuAction {
    private final String keyName;
    private final boolean toggle;
    private final KeybindDriver driver;

    public KeybindAction(String keyName, boolean toggle, KeybindDriver driver) {
        this.keyName = Objects.requireNonNull(keyName, "keyName").trim();
        this.toggle = toggle;
        this.driver = Objects.requireNonNull(driver, "driver");
    }

    public String keyName() {
        return keyName;
    }

    public boolean toggle() {
        return toggle;
    }

    public static KeyMapping findKeyMapping(Minecraft minecraft, String keyName) {
        if (minecraft == null || minecraft.options == null || minecraft.options.keyMappings == null || keyName == null || keyName.isBlank()) {
            return null;
        }
        for (KeyMapping mapping : minecraft.options.keyMappings) {
            if (mapping != null && mapping.getName().equalsIgnoreCase(keyName)) {
                return mapping;
            }
        }
        return null;
    }

    @Override
    public ActionOutcome execute(String traceId) {
        Minecraft minecraft = Minecraft.getInstance();
        KeyMapping mapping = findKeyMapping(minecraft, keyName);
        if (mapping == null) {
            CfmLog.LOGGER.warn(
                "event=action.keybind.unavailable trace_id={} module=action class=KeybindAction method=execute error_code=CFM_KEYBIND_NOT_FOUND outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }
        if (toggle) {
            boolean active = driver.toggleKey(mapping);
            CfmLog.LOGGER.debug(
                "event=action.keybind.toggled trace_id={} module=action class=KeybindAction method=execute active={} status=success",
                traceId,
                active
            );
        } else {
            driver.fireKey(mapping);
            CfmLog.LOGGER.debug(
                "event=action.keybind.fired trace_id={} module=action class=KeybindAction method=execute status=success",
                traceId
            );
        }
        return ActionOutcome.SUCCESS;
    }
}
