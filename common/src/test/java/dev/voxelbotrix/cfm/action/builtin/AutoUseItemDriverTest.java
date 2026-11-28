package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AutoUseItemDriverTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void holdsUseKeyUntilSingleConsumableCompletesAndRestoresHotbarSlot() {
        Minecraft minecraft = mock(Minecraft.class);
        Options options = mock(Options.class);
        KeyMapping keyUse = mock(KeyMapping.class);
        LocalPlayer player = mock(LocalPlayer.class);
        ClientLevel level = mock(ClientLevel.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        Inventory inventory = mock(Inventory.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);

        ItemStack apple = new ItemStack(Items.GOLDEN_APPLE, 2);
        ItemStack afterOneBite = new ItemStack(Items.GOLDEN_APPLE, 1);

        setField(minecraft, "options", options);
        minecraft.player = player;
        minecraft.level = level;
        minecraft.gameMode = gameMode;
        setField(options, "keyUse", keyUse);
        setField(player, "connection", connection);

        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getSelectedSlot()).thenReturn(5);
        when(player.isAlive()).thenReturn(true);
        when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(apple);
        when(gameMode.useItem(player, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.CONSUME);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItemRemainingTicks()).thenReturn(32, 30, 15);

        AutoUseItemDriver driver = new AutoUseItemDriver();
        assertTrue(driver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, 1, -1, "cfm-auto-eat"));
        assertTrue(driver.isActive());
        verify(keyUse, atLeastOnce()).setDown(true);

        driver.onClientTick(minecraft, false);
        assertTrue(driver.isActive());

        when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(afterOneBite);
        when(player.isUsingItem()).thenReturn(false);
        driver.onClientTick(minecraft, false);

        assertFalse(driver.isActive());
        verify(keyUse, atLeastOnce()).setDown(false);
        verify(inventory).setSelectedSlot(1);
        verify(connection).send(any(ServerboundSetCarriedItemPacket.class));
        verify(gameMode, never()).releaseUsingItem(player);
    }

    @Test
    void stopsImmediatelyWhenRemainingTicksResetForSecondBiteAndRestoresBackpackSwap() {
        Minecraft minecraft = mock(Minecraft.class);
        Options options = mock(Options.class);
        KeyMapping keyUse = mock(KeyMapping.class);
        LocalPlayer player = mock(LocalPlayer.class);
        ClientLevel level = mock(ClientLevel.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        Inventory inventory = mock(Inventory.class);
        InventoryMenu menu = mock(InventoryMenu.class);

        ItemStack bread = new ItemStack(Items.BREAD, 5);
        setField(minecraft, "options", options);
        minecraft.player = player;
        minecraft.level = level;
        minecraft.gameMode = gameMode;
        setField(options, "keyUse", keyUse);
        setField(player, "inventoryMenu", menu);

        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getSelectedSlot()).thenReturn(2);
        when(player.isAlive()).thenReturn(true);
        when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(bread);
        when(gameMode.useItem(player, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.CONSUME);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItemRemainingTicks()).thenReturn(32, 10, 32);

        AutoUseItemDriver driver = new AutoUseItemDriver();
        assertTrue(driver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, 2, 18, "cfm-second-bite"));

        driver.onClientTick(minecraft, false);
        assertTrue(driver.isActive());

        driver.onClientTick(minecraft, false);
        assertFalse(driver.isActive());
        verify(keyUse, atLeastOnce()).setDown(false);
        verify(gameMode).releaseUsingItem(player);
        verify(gameMode).handleInventoryMouseClick(menu.containerId, 18, 2, ClickType.SWAP, player);
    }

    @Test
    void restoresImmediatelyIfItemCannotStartUsing() {
        Minecraft minecraft = mock(Minecraft.class);
        Options options = mock(Options.class);
        KeyMapping keyUse = mock(KeyMapping.class);
        LocalPlayer player = mock(LocalPlayer.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        Inventory inventory = mock(Inventory.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);

        ItemStack steak = new ItemStack(Items.COOKED_BEEF, 4);
        setField(minecraft, "options", options);
        minecraft.player = player;
        minecraft.gameMode = gameMode;
        setField(options, "keyUse", keyUse);
        setField(player, "connection", connection);

        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getSelectedSlot()).thenReturn(4);
        when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(steak);
        when(gameMode.useItem(player, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.PASS);
        when(player.isUsingItem()).thenReturn(false);

        AutoUseItemDriver driver = new AutoUseItemDriver();
        assertFalse(driver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, 0, -1, "cfm-full-hunger"));
        assertFalse(driver.isActive());
        verify(keyUse, never()).setDown(true);
        verify(inventory).setSelectedSlot(0);
    }

    @Test
    void releasesBowAtEndOfChargeDuration() {
        Minecraft minecraft = mock(Minecraft.class);
        Options options = mock(Options.class);
        KeyMapping keyUse = mock(KeyMapping.class);
        LocalPlayer player = mock(LocalPlayer.class);
        ClientLevel level = mock(ClientLevel.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        Inventory inventory = mock(Inventory.class);

        ItemStack bow = new ItemStack(Items.BOW);
        setField(minecraft, "options", options);
        minecraft.player = player;
        minecraft.level = level;
        minecraft.gameMode = gameMode;
        setField(options, "keyUse", keyUse);

        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getSelectedSlot()).thenReturn(0);
        when(player.isAlive()).thenReturn(true);
        when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(bow);
        when(gameMode.useItem(player, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.CONSUME);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItemRemainingTicks()).thenReturn(72000);

        AutoUseItemDriver driver = new AutoUseItemDriver();
        assertTrue(driver.startAutoUse(minecraft, InteractionHand.MAIN_HAND, false, -1, -1, "cfm-bow-charge"));
        int expectedTicks = AutoUseItemDriver.computeHoldDurationTicks(bow, player);
        for (int tick = 0; tick < expectedTicks; tick++) {
            driver.onClientTick(minecraft, false);
        }

        assertFalse(driver.isActive());
        verify(gameMode).releaseUsingItem(player);
        verify(keyUse, atLeastOnce()).setDown(false);
    }

    private static void setField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not set mocked field " + fieldName, exception);
        }
    }
}
