package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.MenuAction;
import dev.voxelbotrix.cfm.api.ActionAvailability;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.platform.CfmPlatform;
import dev.voxelbotrix.cfm.platform.PlatformServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Objects;

public final class ItemUseAction implements MenuAction {
    private static final AutoUseItemDriver SHARED_DRIVER = new AutoUseItemDriver();

    private final ItemStack targetStack;
    private final String itemData;
    private final ItemUseMode mode;
    private final AutoUseItemDriver autoUseDriver;

    public ItemUseAction(ItemStack targetStack) {
        this(targetStack, "", ItemUseMode.DEFAULT, SHARED_DRIVER);
    }

    public ItemUseAction(ItemStack targetStack, String itemData, ItemUseMode mode) {
        this(targetStack, itemData, mode, SHARED_DRIVER);
    }

    public ItemUseAction(ItemStack targetStack, String itemData, ItemUseMode mode, AutoUseItemDriver autoUseDriver) {
        this.targetStack = Objects.requireNonNull(targetStack, "targetStack").copy();
        this.itemData = itemData == null ? "" : itemData.trim();
        this.mode = mode == null ? ItemUseMode.DEFAULT : mode;
        this.autoUseDriver = Objects.requireNonNull(autoUseDriver, "autoUseDriver");
    }

    public static AutoUseItemDriver sharedAutoUseDriver() {
        return SHARED_DRIVER;
    }

    public ItemStack targetStack() {
        return targetStack.copy();
    }

    public String itemData() {
        return itemData;
    }

    public ItemUseMode mode() {
        return mode;
    }

    @Override
    public ActionAvailability checkLiveAvailability() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (player == null) {
            return ActionAvailability.availableNow();
        }
        Inventory inventory = player.getInventory();
        if (inventory == null) {
            return ActionAvailability.availableNow();
        }
        HolderLookup.Provider registries = minecraft.level != null ? minecraft.level.registryAccess() : null;
        int slot = findPreferredSlot(inventory, targetStack, itemData, registries);
        if (slot == Inventory.NOT_FOUND_INDEX) {
            return ActionAvailability.unavailable("CFM_ITEM_NOT_IN_INVENTORY", "Out of item");
        }
        ItemStack matched = inventory.getItem(slot);
        if (mode != ItemUseMode.ONLY_TAKE && player.getCooldowns() != null && player.getCooldowns().isOnCooldown(matched)) {
            return ActionAvailability.unavailable("CFM_ITEM_ON_COOLDOWN", "On cooldown");
        }
        return ActionAvailability.availableNow();
    }

    @Override
    public ActionOutcome execute(String traceId) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (player == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=execute error_code=CFM_PLAYER_UNAVAILABLE outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }

        Inventory inventory = player.getInventory();
        HolderLookup.Provider registries = minecraft.level != null ? minecraft.level.registryAccess() : null;
        int slot = findPreferredSlot(inventory, targetStack, itemData, registries);
        if (slot == Inventory.NOT_FOUND_INDEX) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=execute error_code=CFM_ITEM_NOT_IN_INVENTORY outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }

        ItemStack matchedStack = inventory.getItem(slot);
        if (mode == ItemUseMode.ONLY_TAKE) {
            return equipSlot(minecraft, player, inventory, slot, traceId);
        }

        if (player.getCooldowns() != null && player.getCooldowns().isOnCooldown(matchedStack)) {
            CfmLog.LOGGER.debug(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=execute slot={} error_code=CFM_ITEM_ON_COOLDOWN outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }

        if (mode == ItemUseMode.DEFAULT) {
            return executeTakeAndUse(minecraft, player, inventory, slot, matchedStack, traceId);
        }

        return executeOnlyUse(minecraft, player, inventory, slot, matchedStack, traceId);
    }

    public static int findPreferredSlot(Inventory inventory, ItemStack target) {
        return findPreferredSlot(inventory, target, "", null);
    }

    public static int findPreferredSlot(
        Inventory inventory,
        ItemStack target,
        String itemData,
        HolderLookup.Provider registries
    ) {
        if (inventory == null || target == null || target.isEmpty()) {
            return Inventory.NOT_FOUND_INDEX;
        }
        int containerSize = inventory.getContainerSize();
        int selectedSlot = inventory.getSelectedSlot();
        if (Inventory.isHotbarSlot(selectedSlot) && selectedSlot < containerSize
            && ItemStackSnapshot.matches(inventory.getItem(selectedSlot), target, itemData, registries)) {
            return selectedSlot;
        }

        if (Inventory.SLOT_OFFHAND < containerSize
            && ItemStackSnapshot.matches(inventory.getItem(Inventory.SLOT_OFFHAND), target, itemData, registries)) {
            return Inventory.SLOT_OFFHAND;
        }

        int hotbarLimit = Math.min(Inventory.SELECTION_SIZE, containerSize);
        for (int slot = 0; slot < hotbarLimit; slot++) {
            if (slot != selectedSlot && ItemStackSnapshot.matches(inventory.getItem(slot), target, itemData, registries)) {
                return slot;
            }
        }

        int inventoryLimit = Math.min(Inventory.INVENTORY_SIZE, containerSize);
        for (int slot = Inventory.SELECTION_SIZE; slot < inventoryLimit; slot++) {
            if (ItemStackSnapshot.matches(inventory.getItem(slot), target, itemData, registries)) {
                return slot;
            }
        }

        return Inventory.NOT_FOUND_INDEX;
    }

    private static boolean isHoldToUseItem(ItemStack stack, LocalPlayer player) {
        return stack.getUseDuration(player) > 0;
    }

    private ActionOutcome executeTakeAndUse(
        Minecraft minecraft,
        LocalPlayer player,
        Inventory inventory,
        int slot,
        ItemStack matchedStack,
        String traceId
    ) {
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        if (gameMode == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=executeTakeAndUse slot={} error_code=CFM_GAME_MODE_UNAVAILABLE outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }

        InteractionHand hand;
        if (slot == Inventory.SLOT_OFFHAND) {
            hand = InteractionHand.OFF_HAND;
        } else {
            ActionOutcome equipOutcome = equipSlot(minecraft, player, inventory, slot, traceId);
            if (equipOutcome != ActionOutcome.SUCCESS) {
                return equipOutcome;
            }
            hand = InteractionHand.MAIN_HAND;
        }

        if (isHoldToUseItem(matchedStack, player)) {
            autoUseDriver.startAutoUse(minecraft, hand, false, -1, -1, traceId);
            CfmLog.LOGGER.debug(
                "event=action.item_use.dispatched trace_id={} module=action class=ItemUseAction method=executeTakeAndUse mode=default_auto_use slot={} status=success",
                traceId,
                slot
            );
            return ActionOutcome.SUCCESS;
        }

        triggerVanillaHandUse(minecraft, gameMode, player, hand);
        CfmLog.LOGGER.debug(
            "event=action.item_use.dispatched trace_id={} module=action class=ItemUseAction method=executeTakeAndUse mode=default_instant slot={} status=success",
            traceId,
            slot
        );
        return ActionOutcome.SUCCESS;
    }

    private ActionOutcome executeOnlyUse(
        Minecraft minecraft,
        LocalPlayer player,
        Inventory inventory,
        int slot,
        ItemStack matchedStack,
        String traceId
    ) {
        if (isHoldToUseItem(matchedStack, player)) {
            return executeHoldOnlyUse(minecraft, player, inventory, slot, traceId);
        }

        PlatformServices platform = CfmPlatform.services();
        if (platform.canSendUseInventoryItem()) {
            platform.sendUseInventoryItem(new UseInventoryItemPayload(slot, traceId));
            CfmLog.LOGGER.debug(
                "event=action.item_use.dispatched trace_id={} module=action class=ItemUseAction method=executeOnlyUse mode=network_payload loader={} slot={} status=success",
                traceId,
                platform.loaderName(),
                slot
            );
            return ActionOutcome.SUCCESS;
        }

        return executeVanillaFallback(minecraft, player, inventory, slot, traceId);
    }

    private ActionOutcome executeHoldOnlyUse(
        Minecraft minecraft,
        LocalPlayer player,
        Inventory inventory,
        int slot,
        String traceId
    ) {
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        if (gameMode == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=executeHoldOnlyUse slot={} error_code=CFM_GAME_MODE_UNAVAILABLE outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }

        int selectedSlot = inventory.getSelectedSlot();
        if (slot == Inventory.SLOT_OFFHAND) {
            autoUseDriver.startAutoUse(minecraft, InteractionHand.OFF_HAND, false, -1, -1, traceId);
            return ActionOutcome.SUCCESS;
        }
        if (slot == selectedSlot) {
            autoUseDriver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, false, -1, -1, traceId);
            return ActionOutcome.SUCCESS;
        }
        if (Inventory.isHotbarSlot(slot)) {
            selectHotbarSlot(player, inventory, slot);
            autoUseDriver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, selectedSlot, -1, traceId);
            return ActionOutcome.SUCCESS;
        }
        if (player.inventoryMenu == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=executeHoldOnlyUse slot={} error_code=CFM_INVENTORY_MENU_UNAVAILABLE outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }
        gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, slot, selectedSlot, ClickType.SWAP, player);
        autoUseDriver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, selectedSlot, slot, traceId);
        return ActionOutcome.SUCCESS;
    }

    private static ActionOutcome equipSlot(
        Minecraft minecraft,
        LocalPlayer player,
        Inventory inventory,
        int slot,
        String traceId
    ) {
        int selectedSlot = inventory.getSelectedSlot();
        if (slot == selectedSlot || slot == Inventory.SLOT_OFFHAND) {
            CfmLog.LOGGER.debug(
                "event=action.item_use.equipped trace_id={} module=action class=ItemUseAction method=equipSlot mode=already_held slot={} status=success",
                traceId,
                slot
            );
            return ActionOutcome.SUCCESS;
        }
        if (Inventory.isHotbarSlot(slot)) {
            selectHotbarSlot(player, inventory, slot);
            CfmLog.LOGGER.debug(
                "event=action.item_use.equipped trace_id={} module=action class=ItemUseAction method=equipSlot mode=hotbar_select slot={} status=success",
                traceId,
                slot
            );
            return ActionOutcome.SUCCESS;
        }
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        if (gameMode == null || player.inventoryMenu == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=equipSlot slot={} error_code=CFM_GAME_MODE_UNAVAILABLE outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }
        gameMode.handleInventoryMouseClick(
            player.inventoryMenu.containerId,
            slot,
            selectedSlot,
            ClickType.SWAP,
            player
        );
        CfmLog.LOGGER.debug(
            "event=action.item_use.equipped trace_id={} module=action class=ItemUseAction method=equipSlot mode=backpack_swap slot={} target_hotbar={} status=success",
            traceId,
            slot,
            selectedSlot
        );
        return ActionOutcome.SUCCESS;
    }

    private static ActionOutcome executeVanillaFallback(
        Minecraft minecraft,
        LocalPlayer player,
        Inventory inventory,
        int slot,
        String traceId
    ) {
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        if (gameMode == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=executeVanillaFallback slot={} error_code=CFM_GAME_MODE_UNAVAILABLE outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }

        int selectedSlot = inventory.getSelectedSlot();
        if (slot == Inventory.SLOT_OFFHAND) {
            triggerVanillaHandUse(minecraft, gameMode, player, InteractionHand.OFF_HAND);
            logVanillaDispatch(traceId, "offhand", slot);
            return ActionOutcome.SUCCESS;
        }

        if (slot == selectedSlot) {
            triggerVanillaHandUse(minecraft, gameMode, player, InteractionHand.MAIN_HAND);
            logVanillaDispatch(traceId, "mainhand", slot);
            return ActionOutcome.SUCCESS;
        }

        if (Inventory.isHotbarSlot(slot)) {
            selectHotbarSlot(player, inventory, slot);
            try {
                triggerVanillaHandUse(minecraft, gameMode, player, InteractionHand.MAIN_HAND);
            } finally {
                selectHotbarSlot(player, inventory, selectedSlot);
            }
            logVanillaDispatch(traceId, "hotbar_swap", slot);
            return ActionOutcome.SUCCESS;
        }

        if (player.inventoryMenu == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.unavailable trace_id={} module=action class=ItemUseAction method=executeVanillaFallback slot={} error_code=CFM_INVENTORY_MENU_UNAVAILABLE outcome=unavailable",
                traceId,
                slot
            );
            return ActionOutcome.UNAVAILABLE;
        }

        int containerId = player.inventoryMenu.containerId;
        gameMode.handleInventoryMouseClick(containerId, slot, selectedSlot, ClickType.SWAP, player);
        try {
            triggerVanillaHandUse(minecraft, gameMode, player, InteractionHand.MAIN_HAND);
        } finally {
            gameMode.handleInventoryMouseClick(containerId, slot, selectedSlot, ClickType.SWAP, player);
        }
        logVanillaDispatch(traceId, "backpack_swap", slot);
        return ActionOutcome.SUCCESS;
    }

    private static void triggerVanillaHandUse(
        Minecraft minecraft,
        MultiPlayerGameMode gameMode,
        LocalPlayer player,
        InteractionHand hand
    ) {
        HitResult hitResult = minecraft.hitResult;
        if (hitResult instanceof EntityHitResult entityHit && entityHit.getEntity() != null) {
            InteractionResult entityAt = gameMode.interactAt(player, entityHit.getEntity(), entityHit, hand);
            if (entityAt != null && entityAt.consumesAction()) {
                player.swing(hand);
                return;
            }
            InteractionResult entityDirect = gameMode.interact(player, entityHit.getEntity(), hand);
            if (entityDirect != null && entityDirect.consumesAction()) {
                player.swing(hand);
                return;
            }
        } else if (hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
            InteractionResult blockResult = gameMode.useItemOn(player, hand, blockHit);
            if (blockResult != null && blockResult.consumesAction()) {
                player.swing(hand);
                return;
            }
        }

        InteractionResult airResult = gameMode.useItem(player, hand);
        if (airResult != null && airResult.consumesAction()) {
            player.swing(hand);
        }
    }

    private static void selectHotbarSlot(LocalPlayer player, Inventory inventory, int slot) {
        inventory.setSelectedSlot(slot);
        if (player.connection != null) {
            player.connection.send(new ServerboundSetCarriedItemPacket(slot));
        }
    }

    private static void logVanillaDispatch(String traceId, String path, int slot) {
        CfmLog.LOGGER.debug(
            "event=action.item_use.dispatched trace_id={} module=action class=ItemUseAction method=executeVanillaFallback mode=vanilla_{} slot={} status=success",
            traceId,
            path,
            slot
        );
    }
}
