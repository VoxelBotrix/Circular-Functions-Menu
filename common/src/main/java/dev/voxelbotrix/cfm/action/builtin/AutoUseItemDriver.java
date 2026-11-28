package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.logging.CfmLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;

public final class AutoUseItemDriver {
    private static final int DEFAULT_BOW_CHARGE_TICKS = 22;
    private static final int DEFAULT_TRIDENT_CHARGE_TICKS = 14;
    private static final int DEFAULT_CONTINUOUS_HOLD_TICKS = 30;
    private static final int CONSUMABLE_BUFFER_TICKS = 6;

    private ActiveUseSession activeSession;

    public boolean isActive() {
        return activeSession != null;
    }

    public boolean startAutoUse(
        Minecraft minecraft,
        InteractionHand hand,
        boolean restoreAfter,
        int originalHotbarSlot,
        int swappedBackpackSlot,
        String traceId
    ) {
        if (minecraft == null || minecraft.player == null || minecraft.gameMode == null) {
            return false;
        }
        if (activeSession != null) {
            finishSession(minecraft, true);
        }

        LocalPlayer player = minecraft.player;
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        ItemStack stack = player.getItemInHand(hand);
        if (stack == null || stack.isEmpty()) {
            restoreInventoryIfNeeded(player, gameMode, restoreAfter, originalHotbarSlot, swappedBackpackSlot);
            return false;
        }

        int targetTicks = computeHoldDurationTicks(stack, player);
        int activeHotbarSlot = player.getInventory() != null ? player.getInventory().getSelectedSlot() : -1;
        Item initialItem = stack.getItem();
        int initialCount = stack.getCount();

        InteractionResult startResult = gameMode.useItem(player, hand);
        boolean startedUsing = player.isUsingItem();
        if (!startedUsing) {
            restoreInventoryIfNeeded(player, gameMode, restoreAfter, originalHotbarSlot, swappedBackpackSlot);
            CfmLog.LOGGER.debug(
                "event=action.item_use.auto_use_not_started trace_id={} module=action class=AutoUseItemDriver method=startAutoUse hand={} consumes={} status=completed",
                traceId,
                hand.name().toLowerCase(),
                startResult != null && startResult.consumesAction()
            );
            return startResult != null && startResult.consumesAction();
        }

        if (minecraft.options != null && minecraft.options.keyUse != null) {
            minecraft.options.keyUse.setDown(true);
        }
        activeSession = new ActiveUseSession(
            hand,
            restoreAfter,
            originalHotbarSlot,
            swappedBackpackSlot,
            activeHotbarSlot,
            initialItem,
            initialCount,
            player.getUseItemRemainingTicks(),
            targetTicks,
            shouldReleaseAtTimeout(stack),
            traceId
        );
        CfmLog.LOGGER.debug(
            "event=action.item_use.auto_use_started trace_id={} module=action class=AutoUseItemDriver method=startAutoUse hand={} ticks={} restore={} status=started",
            traceId,
            hand.name().toLowerCase(),
            targetTicks,
            restoreAfter
        );
        return true;
    }

    public void onClientTick(Minecraft minecraft, boolean allowCurrentScreen) {
        if (activeSession == null) {
            return;
        }
        if (minecraft == null || minecraft.player == null || minecraft.level == null) {
            releaseUseKey(minecraft);
            activeSession = null;
            return;
        }

        LocalPlayer player = minecraft.player;
        if (!player.isAlive() || (minecraft.screen != null && !allowCurrentScreen)) {
            finishSession(minecraft, true);
            return;
        }

        if (activeSession.hand == InteractionHand.MAIN_HAND
            && player.getInventory() != null
            && activeSession.activeHotbarSlot >= 0
            && player.getInventory().getSelectedSlot() != activeSession.activeHotbarSlot) {
            releaseUseKey(minecraft);
            activeSession = null;
            return;
        }

        ItemStack currentHandStack = player.getItemInHand(activeSession.hand);
        boolean consumedOrTransformed = currentHandStack == null
            || currentHandStack.isEmpty()
            || currentHandStack.getItem() != activeSession.initialItem
            || currentHandStack.getCount() < activeSession.initialCount;
        if (consumedOrTransformed) {
            finishSession(minecraft, player.isUsingItem());
            return;
        }

        if (!player.isUsingItem()) {
            finishSession(minecraft, false);
            return;
        }

        int currentRemaining = player.getUseItemRemainingTicks();
        if (activeSession.lastUseRemainingTicks > 0 && currentRemaining > activeSession.lastUseRemainingTicks) {
            finishSession(minecraft, true);
            return;
        }
        activeSession.lastUseRemainingTicks = currentRemaining;

        activeSession.ticksRemaining--;
        if (activeSession.ticksRemaining <= 0) {
            finishSession(minecraft, activeSession.releaseAtTimeout);
            return;
        }

        if (minecraft.options != null && minecraft.options.keyUse != null) {
            minecraft.options.keyUse.setDown(true);
        }
    }

    public void cancel(Minecraft minecraft) {
        if (activeSession == null) {
            return;
        }
        finishSession(minecraft, true);
    }

    public static int computeHoldDurationTicks(ItemStack stack, LocalPlayer player) {
        int duration = stack.getUseDuration(player);
        ItemUseAnimation animation = stack.getUseAnimation();
        if (animation == ItemUseAnimation.BOW) {
            return DEFAULT_BOW_CHARGE_TICKS;
        }
        if (animation == ItemUseAnimation.TRIDENT) {
            return DEFAULT_TRIDENT_CHARGE_TICKS;
        }
        if (duration > 0 && duration <= 200) {
            return duration + CONSUMABLE_BUFFER_TICKS;
        }
        return DEFAULT_CONTINUOUS_HOLD_TICKS;
    }

    private static boolean shouldReleaseAtTimeout(ItemStack stack) {
        ItemUseAnimation animation = stack.getUseAnimation();
        return animation == ItemUseAnimation.BOW
            || animation == ItemUseAnimation.TRIDENT
            || animation == ItemUseAnimation.CROSSBOW
            || animation == ItemUseAnimation.BLOCK
            || animation == ItemUseAnimation.SPYGLASS;
    }

    private void finishSession(Minecraft minecraft, boolean releaseIfStillUsing) {
        ActiveUseSession session = activeSession;
        activeSession = null;
        if (session == null) {
            return;
        }
        releaseUseKey(minecraft);
        if (minecraft == null || minecraft.player == null || minecraft.gameMode == null) {
            return;
        }
        LocalPlayer player = minecraft.player;
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        if (releaseIfStillUsing && player.isUsingItem()) {
            gameMode.releaseUsingItem(player);
        }
        restoreInventoryIfNeeded(
            player,
            gameMode,
            session.restoreAfter,
            session.originalHotbarSlot,
            session.swappedBackpackSlot
        );
        CfmLog.LOGGER.debug(
            "event=action.item_use.auto_use_completed trace_id={} module=action class=AutoUseItemDriver method=finishSession restore={} status=success",
            session.traceId,
            session.restoreAfter
        );
    }

    private static void releaseUseKey(Minecraft minecraft) {
        if (minecraft != null && minecraft.options != null && minecraft.options.keyUse != null) {
            minecraft.options.keyUse.setDown(false);
        }
    }

    private static void restoreInventoryIfNeeded(
        LocalPlayer player,
        MultiPlayerGameMode gameMode,
        boolean restoreAfter,
        int originalHotbarSlot,
        int swappedBackpackSlot
    ) {
        if (!restoreAfter || player == null) {
            return;
        }
        Inventory inventory = player.getInventory();
        if (swappedBackpackSlot >= 0 && gameMode != null && player.inventoryMenu != null && originalHotbarSlot >= 0) {
            gameMode.handleInventoryMouseClick(
                player.inventoryMenu.containerId,
                swappedBackpackSlot,
                originalHotbarSlot,
                ClickType.SWAP,
                player
            );
            return;
        }
        if (inventory != null && originalHotbarSlot >= 0 && Inventory.isHotbarSlot(originalHotbarSlot)) {
            inventory.setSelectedSlot(originalHotbarSlot);
            if (player.connection != null) {
                player.connection.send(new ServerboundSetCarriedItemPacket(originalHotbarSlot));
            }
        }
    }

    private static final class ActiveUseSession {
        private final InteractionHand hand;
        private final boolean restoreAfter;
        private final int originalHotbarSlot;
        private final int swappedBackpackSlot;
        private final int activeHotbarSlot;
        private final Item initialItem;
        private final int initialCount;
        private int lastUseRemainingTicks;
        private int ticksRemaining;
        private final boolean releaseAtTimeout;
        private final String traceId;

        private ActiveUseSession(
            InteractionHand hand,
            boolean restoreAfter,
            int originalHotbarSlot,
            int swappedBackpackSlot,
            int activeHotbarSlot,
            Item initialItem,
            int initialCount,
            int lastUseRemainingTicks,
            int ticksRemaining,
            boolean releaseAtTimeout,
            String traceId
        ) {
            this.hand = hand;
            this.restoreAfter = restoreAfter;
            this.originalHotbarSlot = originalHotbarSlot;
            this.swappedBackpackSlot = swappedBackpackSlot;
            this.activeHotbarSlot = activeHotbarSlot;
            this.initialItem = initialItem;
            this.initialCount = initialCount;
            this.lastUseRemainingTicks = lastUseRemainingTicks;
            this.ticksRemaining = ticksRemaining;
            this.releaseAtTimeout = releaseAtTimeout;
            this.traceId = traceId;
        }
    }
}
