package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.logging.CfmLog;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class UseInventoryItemHandler {
    private UseInventoryItemHandler() {
    }

    public static void handleForPlayer(ServerPlayer player, UseInventoryItemPayload payload) {
        String traceId = payload == null ? UseInventoryItemPayload.sanitizeTraceId("") : payload.resolveTraceId();
        if (traceId.isBlank()) {
            traceId = new UseInventoryItemPayload(-1, "").resolveTraceId();
        }
        if (player == null || payload == null) {
            CfmLog.LOGGER.warn(
                "event=action.item_use.server_rejected trace_id={} module=action class=UseInventoryItemHandler method=handleForPlayer packet_id={} error_code=CFM_PACKET_SENDER_UNAVAILABLE outcome=rejected",
                traceId,
                UseInventoryItemPayload.CHANNEL
            );
            return;
        }

        int slot = payload.slot();
        try {
            Inventory inventory = player.getInventory();
            int containerSize = inventory.getContainerSize();
            if (!isUsableInventorySlot(slot, containerSize)) {
                CfmLog.LOGGER.warn(
                    "event=action.item_use.server_rejected trace_id={} module=action class=UseInventoryItemHandler method=handleForPlayer packet_id={} slot={} inventory_size={} error_code=CFM_INVALID_INVENTORY_SLOT outcome=rejected",
                    traceId,
                    UseInventoryItemPayload.CHANNEL,
                    slot,
                    containerSize
                );
                return;
            }

            ItemStack targetStack = inventory.getItem(slot);
            if (targetStack.isEmpty()) {
                CfmLog.LOGGER.warn(
                    "event=action.item_use.server_rejected trace_id={} module=action class=UseInventoryItemHandler method=handleForPlayer packet_id={} slot={} error_code=CFM_SLOT_EMPTY outcome=rejected",
                    traceId,
                    UseInventoryItemPayload.CHANNEL,
                    slot
                );
                return;
            }

            if (player.getCooldowns() != null && player.getCooldowns().isOnCooldown(targetStack)) {
                CfmLog.LOGGER.debug(
                    "event=action.item_use.server_rejected trace_id={} module=action class=UseInventoryItemHandler method=handleForPlayer packet_id={} slot={} error_code=CFM_ITEM_ON_COOLDOWN outcome=rejected",
                    traceId,
                    UseInventoryItemPayload.CHANNEL,
                    slot
                );
                return;
            }

            useItemFromSlot(player, inventory, slot);
            CfmLog.LOGGER.debug(
                "event=action.item_use.server_handled trace_id={} module=action class=UseInventoryItemHandler method=handleForPlayer packet_id={} slot={} status=success",
                traceId,
                UseInventoryItemPayload.CHANNEL,
                slot
            );
        } catch (RuntimeException exception) {
            CfmLog.LOGGER.error(
                "event=action.item_use.server_failed trace_id={} module=action class=UseInventoryItemHandler method=handleForPlayer packet_id={} slot={} error_code=CFM_ITEM_USE_SERVER_FAILED outcome=failure",
                traceId,
                UseInventoryItemPayload.CHANNEL,
                slot,
                exception
            );
            throw exception;
        }
    }

    public static boolean isUsableInventorySlot(int slot, int containerSize) {
        if (slot < 0 || slot >= containerSize) {
            return false;
        }
        return slot < Inventory.INVENTORY_SIZE || slot == Inventory.SLOT_OFFHAND;
    }

    private static void useItemFromSlot(ServerPlayer player, Inventory inventory, int slot) {
        if (slot == Inventory.SLOT_OFFHAND) {
            executeInteractionInHand(player, InteractionHand.OFF_HAND);
            player.inventoryMenu.sendAllDataToRemote();
            return;
        }

        int selectedSlot = inventory.getSelectedSlot();
        if (slot == selectedSlot) {
            executeInteractionInHand(player, InteractionHand.MAIN_HAND);
            player.inventoryMenu.sendAllDataToRemote();
            return;
        }

        ItemStack targetStack = inventory.getItem(slot);
        ItemStack originalHeld = inventory.getItem(selectedSlot);
        boolean swapped = false;
        RuntimeException operationFailure = null;
        try {
            inventory.setItem(selectedSlot, targetStack);
            inventory.setItem(slot, originalHeld);
            swapped = true;
            executeInteractionInHand(player, InteractionHand.MAIN_HAND);
        } catch (RuntimeException exception) {
            operationFailure = exception;
            throw exception;
        } finally {
            if (swapped) {
                try {
                    ItemStack updatedTarget = inventory.getItem(selectedSlot);
                    ItemStack slotRemainder = inventory.getItem(slot);
                    if (originalHeld.isEmpty() && !slotRemainder.isEmpty()) {
                        inventory.setItem(selectedSlot, ItemStack.EMPTY);
                        inventory.setItem(slot, updatedTarget);
                        inventory.placeItemBackInInventory(slotRemainder);
                    } else {
                        inventory.setItem(slot, updatedTarget);
                        inventory.setItem(selectedSlot, originalHeld);
                    }
                    player.inventoryMenu.sendAllDataToRemote();
                } catch (RuntimeException restoreFailure) {
                    if (operationFailure == null) {
                        throw restoreFailure;
                    }
                    if (operationFailure != restoreFailure) {
                        operationFailure.addSuppressed(restoreFailure);
                    }
                }
            }
        }
    }

    private static InteractionResult executeInteractionInHand(ServerPlayer player, InteractionHand hand) {
        EntityHitResult entityHit = pickEntity(player, player.entityInteractionRange());
        if (entityHit != null && entityHit.getEntity() != null) {
            InteractionResult entityResult = player.interactOn(entityHit.getEntity(), hand);
            if (entityResult != null && entityResult.consumesAction()) {
                player.swing(hand);
                return entityResult;
            }
        }

        HitResult blockPick = pickBlock(player, player.blockInteractionRange());
        if (blockPick instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
            InteractionResult blockResult = player.gameMode.useItemOn(
                player,
                player.level(),
                player.getItemInHand(hand),
                hand,
                blockHit
            );
            if (blockResult != null && blockResult.consumesAction()) {
                player.swing(hand);
                return blockResult;
            }
        }

        InteractionResult airResult = player.gameMode.useItem(
            player,
            player.level(),
            player.getItemInHand(hand),
            hand
        );
        if (airResult != null && airResult.consumesAction()) {
            player.swing(hand);
        }
        return airResult == null ? InteractionResult.PASS : airResult;
    }

    static EntityHitResult pickEntity(ServerPlayer player, double reach) {
        if (reach <= 0.0D) {
            return null;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(reach));
        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0D);
        return ProjectileUtil.getEntityHitResult(
            player,
            eye,
            end,
            searchBox,
            entity -> !entity.isSpectator() && entity.isPickable(),
            reach * reach
        );
    }

    static HitResult pickBlock(ServerPlayer player, double reach) {
        if (reach <= 0.0D) {
            return null;
        }
        return player.pick(reach, 1.0F, false);
    }
}
