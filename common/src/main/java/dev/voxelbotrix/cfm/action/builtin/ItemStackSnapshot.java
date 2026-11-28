package dev.voxelbotrix.cfm.action.builtin;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Objects;
import java.util.Optional;

public final class ItemStackSnapshot {
    private static final Gson GSON = new Gson();

    private ItemStackSnapshot() {
    }

    public static HolderLookup.Provider activeRegistries() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        return minecraft.level.registryAccess();
    }

    public static DataComponentPatch normalizeForMatch(DataComponentPatch patch) {
        if (patch == null || patch.isEmpty()) {
            return DataComponentPatch.EMPTY;
        }
        return patch.forget(ItemStackSnapshot::isVolatileComponent);
    }

    private static boolean isVolatileComponent(DataComponentType<?> type) {
        return type == DataComponents.DAMAGE || type == DataComponents.REPAIR_COST;
    }

    public static String encodeComponents(ItemStack stack, HolderLookup.Provider registries) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        DataComponentPatch normalized = normalizeForMatch(stack.getComponentsPatch());
        if (normalized.isEmpty()) {
            return "";
        }
        DynamicOps<JsonElement> ops = serializationOps(registries);
        Optional<JsonElement> encoded = DataComponentPatch.CODEC.encodeStart(ops, normalized).result();
        if (encoded.isEmpty()) {
            return "";
        }
        String json = GSON.toJson(encoded.get());
        return "{}".equals(json) ? "" : json;
    }

    public static DataComponentPatch decodeComponents(String itemData, HolderLookup.Provider registries) {
        if (itemData == null || itemData.isBlank()) {
            return DataComponentPatch.EMPTY;
        }
        try {
            JsonElement parsed = JsonParser.parseString(itemData);
            DynamicOps<JsonElement> ops = serializationOps(registries);
            return DataComponentPatch.CODEC.parse(ops, parsed)
                .result()
                .map(ItemStackSnapshot::normalizeForMatch)
                .orElse(DataComponentPatch.EMPTY);
        } catch (RuntimeException ignored) {
            return DataComponentPatch.EMPTY;
        }
    }

    public static ItemStack resolveDisplayStack(String itemId, String itemData) {
        return resolveDisplayStack(itemId, itemData, activeRegistries());
    }

    public static ItemStack resolveDisplayStack(String itemId, String itemData, HolderLookup.Provider registries) {
        Item item = BuiltinActionProviders.resolveItem(itemId);
        if (item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        if (itemData != null && !itemData.isBlank()) {
            DataComponentPatch patch = decodeComponents(itemData, registries);
            if (!patch.isEmpty()) {
                stack.applyComponentsAndValidate(patch);
            }
        }
        return stack;
    }

    public static boolean matches(
        ItemStack candidate,
        ItemStack targetBase,
        String targetItemData,
        HolderLookup.Provider registries
    ) {
        if (candidate == null || candidate.isEmpty() || targetBase == null || targetBase.isEmpty()) {
            return false;
        }
        if (!ItemStack.isSameItem(targetBase, candidate)) {
            return false;
        }
        if (targetItemData == null || targetItemData.isBlank()) {
            return true;
        }
        DataComponentPatch expectedPatch = decodeComponents(targetItemData, registries);
        if (expectedPatch.isEmpty()) {
            return true;
        }
        DataComponentPatch candidatePatch = normalizeForMatch(candidate.getComponentsPatch());
        return Objects.equals(expectedPatch, candidatePatch);
    }

    private static DynamicOps<JsonElement> serializationOps(HolderLookup.Provider registries) {
        return registries != null ? registries.createSerializationContext(JsonOps.INSTANCE) : JsonOps.INSTANCE;
    }
}
