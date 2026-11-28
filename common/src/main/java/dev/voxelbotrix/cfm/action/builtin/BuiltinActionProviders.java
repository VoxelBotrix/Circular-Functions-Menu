package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionAvailability;
import dev.voxelbotrix.cfm.api.ActionExecutionContext;
import dev.voxelbotrix.cfm.api.ActionPayload;
import dev.voxelbotrix.cfm.api.CfmActionProvider;
import dev.voxelbotrix.cfm.api.CfmActionRegistry;
import dev.voxelbotrix.cfm.api.CfmActionResult;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Objects;

public final class BuiltinActionProviders {
    private BuiltinActionProviders() {
    }

    public static void registerAll(CfmActionRegistry registry, KeybindDriver keybindDriver) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(keybindDriver, "keybindDriver");

        registerIfAbsent(registry, itemUseProvider());
        registerIfAbsent(registry, keybindProvider(keybindDriver));
        registerIfAbsent(registry, commandProvider());
    }

    private static void registerIfAbsent(CfmActionRegistry registry, CfmActionProvider provider) {
        if (registry.find(provider.actionTypeId()).isEmpty()) {
            registry.register(provider);
        }
    }

    public static CfmActionProvider itemUseProvider() {
        return new CfmActionProvider() {
            @Override
            public String actionTypeId() {
                return BuiltinActionIds.ITEM_USE;
            }

            @Override
            public String displayName() {
                return "Use Item";
            }

            @Override
            public boolean isSensitive() {
                return true;
            }

            @Override
            public ActionAvailability checkAvailability(ActionPayload payload) {
                Item item = resolveItem(payload.getString("item").orElse(""));
                if (item == Items.AIR) {
                    return ActionAvailability.unavailable("CFM_ITEM_UNREGISTERED", "Item is not registered");
                }
                return ActionAvailability.availableNow();
            }

            @Override
            public CfmActionResult execute(ActionPayload payload, ActionExecutionContext context) {
                Item item = resolveItem(payload.getString("item").orElse(""));
                if (item == Items.AIR) {
                    return CfmActionResult.unavailable("CFM_ITEM_UNREGISTERED", "Item is not registered");
                }
                String itemData = payload.getString("itemData").orElse("");
                ItemUseMode mode = ItemUseMode.fromId(payload.getString("itemMode").orElse(""));
                ActionOutcome outcome = new ItemUseAction(new ItemStack(item), itemData, mode).execute(context.traceId());
                return toResult(outcome, "CFM_ITEM_USE_UNAVAILABLE");
            }
        };
    }

    public static CfmActionProvider keybindProvider(KeybindDriver keybindDriver) {
        return new CfmActionProvider() {
            @Override
            public String actionTypeId() {
                return BuiltinActionIds.KEYBIND;
            }

            @Override
            public String displayName() {
                return "Keybind";
            }

            @Override
            public ActionAvailability checkAvailability(ActionPayload payload) {
                String key = payload.getString("key").orElse("");
                if (key.isBlank()) {
                    return ActionAvailability.unavailable("CFM_KEYBIND_MISSING", "Keybind name is empty");
                }
                return ActionAvailability.availableNow();
            }

            @Override
            public CfmActionResult execute(ActionPayload payload, ActionExecutionContext context) {
                String key = payload.getString("key").orElse("");
                boolean toggle = payload.getBoolean("toggle", false);
                ActionOutcome outcome = new KeybindAction(key, toggle, keybindDriver).execute(context.traceId());
                return toResult(outcome, "CFM_KEYBIND_UNAVAILABLE");
            }
        };
    }

    public static CfmActionProvider commandProvider() {
        return new CfmActionProvider() {
            @Override
            public String actionTypeId() {
                return BuiltinActionIds.COMMAND;
            }

            @Override
            public String displayName() {
                return "Command / Chat";
            }

            @Override
            public boolean isSensitive() {
                return true;
            }

            @Override
            public ActionAvailability checkAvailability(ActionPayload payload) {
                String command = payload.getString("command").orElse("");
                if (command.isBlank()) {
                    return ActionAvailability.unavailable("CFM_COMMAND_EMPTY", "Command is empty");
                }
                return ActionAvailability.availableNow();
            }

            @Override
            public CfmActionResult execute(ActionPayload payload, ActionExecutionContext context) {
                String command = payload.getString("command").orElse("");
                boolean clipboard = payload.getBoolean("clipboard", false);
                boolean chat = payload.getBoolean("chat", false);
                ActionOutcome outcome = new CommandAction(command, clipboard, chat).execute(context.traceId());
                return toResult(outcome, "CFM_COMMAND_UNAVAILABLE");
            }
        };
    }

    public static Item resolveItem(String itemName) {
        if (itemName == null || itemName.isBlank()) {
            return Items.AIR;
        }
        Identifier itemId = Identifier.tryParse(itemName.trim());
        if (itemId == null) {
            return Items.AIR;
        }
        return BuiltInRegistries.ITEM.get(itemId).map(Holder::value).orElse(Items.AIR);
    }

    private static CfmActionResult toResult(ActionOutcome outcome, String unavailableCode) {
        return switch (outcome) {
            case SUCCESS -> CfmActionResult.success();
            case UNAVAILABLE -> CfmActionResult.unavailable(unavailableCode, "");
            case FAILURE -> CfmActionResult.failure("CFM_ACTION_FAILED", "");
        };
    }
}
