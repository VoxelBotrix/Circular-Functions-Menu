package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.api.ActionAvailability;
import dev.voxelbotrix.cfm.platform.CfmPlatform;
import dev.voxelbotrix.cfm.platform.PlatformServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ItemUseActionTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @AfterEach
    void resetPlatform() {
        CfmPlatform.resetForTesting();
    }

    @Test
    void findPreferredSlotFollowsMainhandOffhandHotbarThenBackpackPriority() {
        ItemStack target = new ItemStack(Items.ENDER_PEARL);
        ItemStack matching = new ItemStack(Items.ENDER_PEARL);
        ItemStack empty = ItemStack.EMPTY;

        Inventory inv = mock(Inventory.class);
        when(inv.getContainerSize()).thenReturn(41);
        when(inv.getSelectedSlot()).thenReturn(2);
        when(inv.getItem(anyInt())).thenReturn(empty);

        when(inv.getItem(15)).thenReturn(matching);
        assertEquals(15, ItemUseAction.findPreferredSlot(inv, target));

        when(inv.getItem(5)).thenReturn(matching);
        assertEquals(5, ItemUseAction.findPreferredSlot(inv, target));

        when(inv.getItem(Inventory.SLOT_OFFHAND)).thenReturn(matching);
        assertEquals(Inventory.SLOT_OFFHAND, ItemUseAction.findPreferredSlot(inv, target));

        when(inv.getItem(2)).thenReturn(matching);
        assertEquals(2, ItemUseAction.findPreferredSlot(inv, target));
    }

    @Test
    void customItemDataMatchesIgnoringDurabilityAndSkipsPlainItems() {
        ItemStack customSword = new ItemStack(Items.DIAMOND_SWORD);
        customSword.set(DataComponents.CUSTOM_NAME, Component.literal("Excalibur"));
        customSword.set(DataComponents.DAMAGE, 10);

        String encoded = ItemStackSnapshot.encodeComponents(customSword, null);
        assertFalse(encoded.isBlank());

        ItemStack damagedCopy = new ItemStack(Items.DIAMOND_SWORD);
        damagedCopy.set(DataComponents.CUSTOM_NAME, Component.literal("Excalibur"));
        damagedCopy.set(DataComponents.DAMAGE, 95);

        ItemStack plainSword = new ItemStack(Items.DIAMOND_SWORD);

        assertTrue(ItemStackSnapshot.matches(damagedCopy, new ItemStack(Items.DIAMOND_SWORD), encoded, null));
        assertFalse(ItemStackSnapshot.matches(plainSword, new ItemStack(Items.DIAMOND_SWORD), encoded, null));

        Inventory inv = mock(Inventory.class);
        when(inv.getContainerSize()).thenReturn(41);
        when(inv.getSelectedSlot()).thenReturn(0);
        when(inv.getItem(anyInt())).thenReturn(ItemStack.EMPTY);
        when(inv.getItem(0)).thenReturn(plainSword);
        when(inv.getItem(20)).thenReturn(damagedCopy);

        assertEquals(20, ItemUseAction.findPreferredSlot(inv, new ItemStack(Items.DIAMOND_SWORD), encoded, null));

        ItemStack display = ItemStackSnapshot.resolveDisplayStack("minecraft:diamond_sword", encoded, null);
        assertEquals("Excalibur", display.getHoverName().getString());
    }

    @Test
    void liveAvailabilityReflectsMissingItemCooldownAndOnlyTakeBypass() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        ItemStack pearl = new ItemStack(Items.ENDER_PEARL);
        minecraft.player = player;
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(0);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);

        ItemUseAction defaultAction = new ItemUseAction(new ItemStack(Items.ENDER_PEARL), "", ItemUseMode.DEFAULT);
        ItemUseAction takeAction = new ItemUseAction(new ItemStack(Items.ENDER_PEARL), "", ItemUseMode.ONLY_TAKE);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            ActionAvailability missing = defaultAction.checkLiveAvailability();
            assertFalse(missing.available());
            assertEquals("CFM_ITEM_NOT_IN_INVENTORY", missing.reasonCode());

            when(inventory.getItem(12)).thenReturn(pearl);
            when(cooldowns.isOnCooldown(pearl)).thenReturn(true);
            ActionAvailability cooling = defaultAction.checkLiveAvailability();
            assertFalse(cooling.available());
            assertEquals("CFM_ITEM_ON_COOLDOWN", cooling.reasonCode());
            assertTrue(takeAction.checkLiveAvailability().available());

            when(cooldowns.isOnCooldown(pearl)).thenReturn(false);
            assertTrue(defaultAction.checkLiveAvailability().available());
        }
    }

    @Test
    void onlyTakeModeEquipsHotbarOrSwapsBackpackWithoutUsingItem() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        InventoryMenu menu = mock(InventoryMenu.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        PlatformServices platform = mock(PlatformServices.class);
        CfmPlatform.installForTesting(platform);
        ItemStack pearl = new ItemStack(Items.ENDER_PEARL);

        minecraft.player = player;
        minecraft.gameMode = gameMode;
        setField(player, "inventoryMenu", menu);
        setField(player, "connection", connection);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(cooldowns.isOnCooldown(pearl)).thenReturn(true);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(1);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);

        ItemUseAction action = new ItemUseAction(new ItemStack(Items.ENDER_PEARL), "", ItemUseMode.ONLY_TAKE);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            when(inventory.getItem(6)).thenReturn(pearl);
            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-take-hotbar"));
            verify(inventory).setSelectedSlot(6);
            verify(connection).send(any(ServerboundSetCarriedItemPacket.class));
            verify(gameMode, never()).useItem(any(), any());
            verifyNoInteractions(platform);

            when(inventory.getItem(6)).thenReturn(ItemStack.EMPTY);
            when(inventory.getItem(22)).thenReturn(pearl);
            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-take-backpack"));
            verify(gameMode).handleInventoryMouseClick(menu.containerId, 22, 1, ClickType.SWAP, player);
            verify(gameMode, never()).useItem(any(), any());
        }
    }

    @Test
    void defaultModeTakesAndUsesInstantAndConsumableItemsKeepingItemInHand() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        AutoUseItemDriver driver = mock(AutoUseItemDriver.class);

        ItemStack pearl = new ItemStack(Items.ENDER_PEARL);
        ItemStack apple = new ItemStack(Items.GOLDEN_APPLE);
        when(gameMode.useItem(player, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.SUCCESS);

        minecraft.player = player;
        minecraft.gameMode = gameMode;
        setField(player, "connection", connection);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(0);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);

        ItemUseAction pearlAction = new ItemUseAction(new ItemStack(Items.ENDER_PEARL), "", ItemUseMode.DEFAULT, driver);
        ItemUseAction appleAction = new ItemUseAction(new ItemStack(Items.GOLDEN_APPLE), "", ItemUseMode.DEFAULT, driver);

        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            when(inventory.getItem(5)).thenReturn(pearl);
            assertEquals(ActionOutcome.SUCCESS, pearlAction.execute("cfm-default-pearl"));
            verify(inventory).setSelectedSlot(5);
            verify(gameMode).useItem(player, InteractionHand.MAIN_HAND);
            verify(inventory, never()).setSelectedSlot(0);

            when(inventory.getItem(5)).thenReturn(ItemStack.EMPTY);
            when(inventory.getItem(7)).thenReturn(apple);
            assertEquals(ActionOutcome.SUCCESS, appleAction.execute("cfm-default-apple"));
            verify(inventory).setSelectedSlot(7);
            verify(driver).startAutoUse(minecraft, InteractionHand.MAIN_HAND, false, -1, -1, "cfm-default-apple");
        }
    }

    @Test
    void onlyUseModeDispatchesSinglePlatformPayloadOnCfmServerForInstantItems() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        PlatformServices platform = mock(PlatformServices.class);
        when(platform.loaderName()).thenReturn("test");
        when(platform.canSendUseInventoryItem()).thenReturn(true);
        CfmPlatform.installForTesting(platform);

        ItemStack pearlA = new ItemStack(Items.ENDER_PEARL);
        ItemStack pearlB = new ItemStack(Items.ENDER_PEARL);
        minecraft.player = player;
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(0);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);
        when(inventory.getItem(4)).thenReturn(pearlA);
        when(inventory.getItem(18)).thenReturn(pearlB);

        ItemUseAction action = new ItemUseAction(new ItemStack(Items.ENDER_PEARL), "", ItemUseMode.ONLY_USE);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-trace-123"));

            ArgumentCaptor<UseInventoryItemPayload> payloadCaptor = ArgumentCaptor.forClass(UseInventoryItemPayload.class);
            verify(platform, times(1)).sendUseInventoryItem(payloadCaptor.capture());
            assertEquals(4, payloadCaptor.getValue().slot());
            assertEquals("cfm-trace-123", payloadCaptor.getValue().traceId());
        }
    }

    @Test
    void onlyUseModeAutoEatsConsumablesAndSchedulesRestore() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        InventoryMenu menu = mock(InventoryMenu.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        AutoUseItemDriver driver = mock(AutoUseItemDriver.class);
        PlatformServices platform = mock(PlatformServices.class);
        CfmPlatform.installForTesting(platform);

        ItemStack apple = new ItemStack(Items.GOLDEN_APPLE);
        minecraft.player = player;
        minecraft.gameMode = gameMode;
        setField(player, "inventoryMenu", menu);
        setField(player, "connection", connection);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(1);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);

        ItemUseAction action = new ItemUseAction(new ItemStack(Items.GOLDEN_APPLE), "", ItemUseMode.ONLY_USE, driver);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            when(inventory.getItem(6)).thenReturn(apple);
            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-only-use-hotbar"));
            verify(inventory).setSelectedSlot(6);
            verify(driver).startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, 1, -1, "cfm-only-use-hotbar");
            verifyNoInteractions(platform);

            when(inventory.getItem(6)).thenReturn(ItemStack.EMPTY);
            when(inventory.getItem(22)).thenReturn(apple);
            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-only-use-backpack"));
            verify(gameMode).handleInventoryMouseClick(menu.containerId, 22, 1, ClickType.SWAP, player);
            verify(driver).startAutoUse(minecraft, InteractionHand.MAIN_HAND, true, 1, 22, "cfm-only-use-backpack");
            verifyNoInteractions(platform);
        }
    }

    @Test
    void onlyUseVanillaFallbackHotbarTemporarilySwitchesUsesBlockAndRestoresSelectedSlot() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        BlockHitResult blockHit = mock(BlockHitResult.class);
        PlatformServices platform = mock(PlatformServices.class);
        when(platform.canSendUseInventoryItem()).thenReturn(false);
        CfmPlatform.installForTesting(platform);

        when(blockHit.getType()).thenReturn(HitResult.Type.BLOCK);
        when(gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit)).thenReturn(InteractionResult.SUCCESS);

        ItemStack torch = new ItemStack(Items.TORCH);
        minecraft.player = player;
        minecraft.gameMode = gameMode;
        minecraft.hitResult = blockHit;
        setField(player, "connection", connection);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(0);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);
        when(inventory.getItem(7)).thenReturn(torch);

        ItemUseAction action = new ItemUseAction(new ItemStack(Items.TORCH), "", ItemUseMode.ONLY_USE);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-vanilla-hotbar"));

            InOrder order = inOrder(inventory, gameMode, player);
            order.verify(inventory).setSelectedSlot(7);
            order.verify(gameMode).useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
            order.verify(player).swing(InteractionHand.MAIN_HAND);
            order.verify(inventory).setSelectedSlot(0);
            verify(gameMode, never()).useItem(any(), any());
        }
    }

    @Test
    void onlyUseVanillaFallbackBackpackSwapsUsesEntityAndRestoresEvenOnException() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        InventoryMenu menu = mock(InventoryMenu.class);
        Entity targetEntity = mock(Entity.class);
        EntityHitResult entityHit = mock(EntityHitResult.class);
        PlatformServices platform = mock(PlatformServices.class);
        when(platform.canSendUseInventoryItem()).thenReturn(false);
        CfmPlatform.installForTesting(platform);

        when(entityHit.getEntity()).thenReturn(targetEntity);
        when(gameMode.interactAt(player, targetEntity, entityHit, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.PASS);
        when(gameMode.interact(player, targetEntity, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.SUCCESS);

        ItemStack shears = new ItemStack(Items.SHEARS);
        minecraft.player = player;
        minecraft.gameMode = gameMode;
        minecraft.hitResult = entityHit;
        setField(player, "inventoryMenu", menu);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(2);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);
        when(inventory.getItem(19)).thenReturn(shears);

        ItemUseAction action = new ItemUseAction(new ItemStack(Items.SHEARS), "", ItemUseMode.ONLY_USE);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-vanilla-backpack"));

            InOrder order = inOrder(gameMode, player);
            order.verify(gameMode).handleInventoryMouseClick(menu.containerId, 19, 2, ClickType.SWAP, player);
            order.verify(gameMode).interactAt(player, targetEntity, entityHit, InteractionHand.MAIN_HAND);
            order.verify(gameMode).interact(player, targetEntity, InteractionHand.MAIN_HAND);
            order.verify(player).swing(InteractionHand.MAIN_HAND);
            order.verify(gameMode).handleInventoryMouseClick(menu.containerId, 19, 2, ClickType.SWAP, player);
        }
    }

    @Test
    void onlyUseVanillaFallbackOffhandUsesOffhandDirectlyWithoutSwapping() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        Inventory inventory = mock(Inventory.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        MultiPlayerGameMode gameMode = mock(MultiPlayerGameMode.class);
        PlatformServices platform = mock(PlatformServices.class);
        when(platform.canSendUseInventoryItem()).thenReturn(false);
        CfmPlatform.installForTesting(platform);

        when(gameMode.useItem(player, InteractionHand.OFF_HAND)).thenReturn(InteractionResult.SUCCESS);

        ItemStack pearl = new ItemStack(Items.ENDER_PEARL);
        minecraft.player = player;
        minecraft.gameMode = gameMode;
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(0);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);
        when(inventory.getItem(Inventory.SLOT_OFFHAND)).thenReturn(pearl);

        ItemUseAction action = new ItemUseAction(new ItemStack(Items.ENDER_PEARL), "", ItemUseMode.ONLY_USE);
        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-vanilla-offhand"));

            verify(gameMode).useItem(player, InteractionHand.OFF_HAND);
            verify(player).swing(InteractionHand.OFF_HAND);
            verify(inventory, never()).setSelectedSlot(anyInt());
            verify(gameMode, never()).handleInventoryMouseClick(anyInt(), anyInt(), anyInt(), any(), any());
        }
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
