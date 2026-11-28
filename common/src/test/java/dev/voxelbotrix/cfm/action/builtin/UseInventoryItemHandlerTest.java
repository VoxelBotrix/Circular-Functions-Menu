package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UseInventoryItemHandlerTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void payloadUsesIndependentCfmChannelAndRoundTripsSlotAndSanitizedTraceId() {
        assertEquals(Identifier.fromNamespaceAndPath("cfm", "packet_use_item"), UseInventoryItemPayload.CHANNEL);

        UseInventoryItemPayload input = new UseInventoryItemPayload(14, "cfm-abc123\r\ninjected");
        assertEquals("cfm-abc123injected", input.traceId());

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            UseInventoryItemPayload.STREAM_CODEC.encode(buffer, input);
            UseInventoryItemPayload decoded = UseInventoryItemPayload.STREAM_CODEC.decode(buffer);
            assertEquals(14, decoded.slot());
            assertEquals("cfm-abc123injected", decoded.traceId());
        } finally {
            buffer.release();
        }
    }

    @Test
    void truncatedPayloadIsRejectedByTheCodec() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer().writeByte(1));
        try {
            assertThrows(IndexOutOfBoundsException.class, () -> UseInventoryItemPayload.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    void rejectsNegativeArmorAndOutOfRangeSlotsBeforeAccessingInventoryItems() {
        assertTrue(UseInventoryItemHandler.isUsableInventorySlot(0, 41));
        assertTrue(UseInventoryItemHandler.isUsableInventorySlot(35, 41));
        assertTrue(UseInventoryItemHandler.isUsableInventorySlot(Inventory.SLOT_OFFHAND, 41));
        assertFalse(UseInventoryItemHandler.isUsableInventorySlot(36, 41));
        assertFalse(UseInventoryItemHandler.isUsableInventorySlot(39, 41));

        for (int slot : new int[]{-1, 36, 37, 38, 39, 41, Integer.MAX_VALUE}) {
            ServerPlayer player = mock(ServerPlayer.class);
            Inventory inventory = mock(Inventory.class);
            when(player.getInventory()).thenReturn(inventory);
            when(inventory.getContainerSize()).thenReturn(41);

            UseInventoryItemHandler.handleForPlayer(player, new UseInventoryItemPayload(slot, "cfm-invalid"));

            verify(inventory, never()).getItem(slot);
        }
    }

    @Test
    void offhandSlotExecutesDirectlyWithoutSwappingMainhand() {
        Fixture fixture = fixture(Inventory.SLOT_OFFHAND, 0);
        when(fixture.gameMode.useItem(fixture.player, fixture.level, fixture.slotStack, InteractionHand.OFF_HAND))
            .thenReturn(InteractionResult.SUCCESS);

        try (MockedStatic<UseInventoryItemHandler> handler = mockStatic(UseInventoryItemHandler.class, CALLS_REAL_METHODS)) {
            handler.when(() -> UseInventoryItemHandler.pickEntity(eq(fixture.player), anyDouble())).thenReturn(null);
            handler.when(() -> UseInventoryItemHandler.pickBlock(eq(fixture.player), anyDouble())).thenReturn(null);

            UseInventoryItemHandler.handleForPlayer(fixture.player, new UseInventoryItemPayload(Inventory.SLOT_OFFHAND, "cfm-offhand"));
        }

        verify(fixture.inventory, never()).setItem(anyInt(), any());
        verify(fixture.gameMode).useItem(fixture.player, fixture.level, fixture.slotStack, InteractionHand.OFF_HAND);
        verify(fixture.player).swing(InteractionHand.OFF_HAND);
        verify(fixture.menu).sendAllDataToRemote();
    }

    @Test
    void entityInteractionTakesPriorityOverBlockAndAirInteraction() {
        Fixture fixture = fixture(12, 0);
        Entity entity = mock(Entity.class);
        EntityHitResult entityHit = mock(EntityHitResult.class);
        when(entityHit.getEntity()).thenReturn(entity);
        when(fixture.player.interactOn(entity, InteractionHand.MAIN_HAND)).thenReturn(InteractionResult.SUCCESS);

        try (MockedStatic<UseInventoryItemHandler> handler = mockStatic(UseInventoryItemHandler.class, CALLS_REAL_METHODS)) {
            handler.when(() -> UseInventoryItemHandler.pickEntity(fixture.player, 3.0D)).thenReturn(entityHit);

            UseInventoryItemHandler.handleForPlayer(fixture.player, new UseInventoryItemPayload(12, "cfm-entity"));
        }

        verify(fixture.player).interactOn(entity, InteractionHand.MAIN_HAND);
        verify(fixture.gameMode, never()).useItemOn(any(), any(), any(), any(), any());
        verify(fixture.gameMode, never()).useItem(any(), any(), any(), any());
        verify(fixture.menu).sendAllDataToRemote();
    }

    @Test
    void backpackUseFallsThroughBlockToAirAndRestoresUpdatedAndOriginalStacks() {
        Fixture fixture = fixture(15, 2);
        BlockHitResult blockHit = mock(BlockHitResult.class);
        when(blockHit.getType()).thenReturn(HitResult.Type.BLOCK);
        ItemStack updatedStack = new ItemStack(Items.BUCKET);
        when(fixture.gameMode.useItemOn(fixture.player, fixture.level, fixture.slotStack, InteractionHand.MAIN_HAND, blockHit))
            .thenReturn(InteractionResult.PASS);
        when(fixture.gameMode.useItem(fixture.player, fixture.level, fixture.slotStack, InteractionHand.MAIN_HAND))
            .thenAnswer(invocation -> {
                when(fixture.inventory.getItem(2)).thenReturn(updatedStack);
                return InteractionResult.SUCCESS;
            });

        try (MockedStatic<UseInventoryItemHandler> handler = mockStatic(UseInventoryItemHandler.class, CALLS_REAL_METHODS)) {
            handler.when(() -> UseInventoryItemHandler.pickEntity(fixture.player, 3.0D)).thenReturn(null);
            handler.when(() -> UseInventoryItemHandler.pickBlock(fixture.player, 4.5D)).thenReturn(blockHit);

            UseInventoryItemHandler.handleForPlayer(fixture.player, new UseInventoryItemPayload(15, "cfm-bucket"));
        }

        InOrder order = inOrder(fixture.inventory, fixture.gameMode, fixture.player, fixture.menu);
        order.verify(fixture.inventory).setItem(2, fixture.slotStack);
        order.verify(fixture.inventory).setItem(15, fixture.heldStack);
        order.verify(fixture.gameMode).useItemOn(fixture.player, fixture.level, fixture.slotStack, InteractionHand.MAIN_HAND, blockHit);
        order.verify(fixture.gameMode).useItem(fixture.player, fixture.level, fixture.slotStack, InteractionHand.MAIN_HAND);
        order.verify(fixture.player).swing(InteractionHand.MAIN_HAND);
        order.verify(fixture.inventory).setItem(15, updatedStack);
        order.verify(fixture.inventory).setItem(2, fixture.heldStack);
        order.verify(fixture.menu).sendAllDataToRemote();
    }

    @Test
    void restoresOriginalHandAndSyncsWhenServerGameModeThrows() {
        Fixture fixture = fixture(14, 1);
        BlockHitResult blockHit = mock(BlockHitResult.class);
        when(blockHit.getType()).thenReturn(HitResult.Type.BLOCK);
        RuntimeException failure = new IllegalStateException("useItemOn failure");
        doThrow(failure).when(fixture.gameMode)
            .useItemOn(fixture.player, fixture.level, fixture.slotStack, InteractionHand.MAIN_HAND, blockHit);

        try (MockedStatic<UseInventoryItemHandler> handler = mockStatic(UseInventoryItemHandler.class, CALLS_REAL_METHODS)) {
            handler.when(() -> UseInventoryItemHandler.pickEntity(fixture.player, 3.0D)).thenReturn(null);
            handler.when(() -> UseInventoryItemHandler.pickBlock(fixture.player, 4.5D)).thenReturn(blockHit);

            RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> UseInventoryItemHandler.handleForPlayer(fixture.player, new UseInventoryItemPayload(14, "cfm-throw")));
            assertSame(failure, thrown);
        }

        verify(fixture.inventory).setItem(14, fixture.slotStack);
        verify(fixture.inventory).setItem(1, fixture.heldStack);
        verify(fixture.menu).sendAllDataToRemote();
    }

    @Test
    void preservesNewlyGeneratedItemPlacedInTemporaryEmptySlot() {
        Fixture fixture = fixture(15, 0, ItemStack.EMPTY);
        ItemStack waterBottle = new ItemStack(Items.POTION);
        ItemStack remainingBottles = new ItemStack(Items.GLASS_BOTTLE, 3);
        when(fixture.gameMode.useItem(fixture.player, fixture.level, fixture.slotStack, InteractionHand.MAIN_HAND))
            .thenAnswer(invocation -> {
                when(fixture.inventory.getItem(0)).thenReturn(remainingBottles);
                when(fixture.inventory.getItem(15)).thenReturn(waterBottle);
                return InteractionResult.SUCCESS;
            });

        try (MockedStatic<UseInventoryItemHandler> handler = mockStatic(UseInventoryItemHandler.class, CALLS_REAL_METHODS)) {
            handler.when(() -> UseInventoryItemHandler.pickEntity(fixture.player, 3.0D)).thenReturn(null);
            handler.when(() -> UseInventoryItemHandler.pickBlock(fixture.player, 4.5D)).thenReturn(null);

            UseInventoryItemHandler.handleForPlayer(fixture.player, new UseInventoryItemPayload(15, "cfm-empty-hand"));
        }

        verify(fixture.inventory).setItem(0, ItemStack.EMPTY);
        verify(fixture.inventory).setItem(15, remainingBottles);
        verify(fixture.inventory).placeItemBackInInventory(waterBottle);
        verify(fixture.menu).sendAllDataToRemote();
    }

    @Test
    void ignoresItemsCurrentlyOnCooldown() {
        Fixture fixture = fixture(10, 0);
        when(fixture.cooldowns.isOnCooldown(fixture.slotStack)).thenReturn(true);

        UseInventoryItemHandler.handleForPlayer(fixture.player, new UseInventoryItemPayload(10, "cfm-cd"));

        verify(fixture.inventory, never()).setItem(anyInt(), any());
        verify(fixture.gameMode, never()).useItem(any(), any(), any(), any());
    }

    private static Fixture fixture(int slot, int selectedSlot) {
        return fixture(slot, selectedSlot, new ItemStack(Items.DIAMOND_PICKAXE));
    }

    private static Fixture fixture(int slot, int selectedSlot, ItemStack heldStack) {
        ServerPlayer player = mock(ServerPlayer.class);
        Inventory inventory = mock(Inventory.class);
        InventoryMenu menu = mock(InventoryMenu.class);
        ServerLevel level = mock(ServerLevel.class);
        ServerPlayerGameMode gameMode = mock(ServerPlayerGameMode.class);
        ItemCooldowns cooldowns = mock(ItemCooldowns.class);
        ItemStack slotStack = new ItemStack(Items.WATER_BUCKET);

        setField(player, "inventoryMenu", menu);
        setField(player, "gameMode", gameMode);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getCooldowns()).thenReturn(cooldowns);
        when(player.level()).thenReturn(level);
        when(player.entityInteractionRange()).thenReturn(3.0D);
        when(player.blockInteractionRange()).thenReturn(4.5D);
        when(inventory.getContainerSize()).thenReturn(41);
        when(inventory.getSelectedSlot()).thenReturn(selectedSlot);
        when(inventory.getItem(anyInt())).thenReturn(ItemStack.EMPTY);
        when(inventory.getItem(slot)).thenReturn(slotStack);
        when(inventory.getItem(selectedSlot)).thenReturn(heldStack);
        when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(slotStack);
        when(player.getItemInHand(InteractionHand.OFF_HAND)).thenReturn(slotStack);
        when(inventory.getItem(selectedSlot)).thenAnswer(invocation -> heldStack);
        when(inventory.getItem(slot)).thenReturn(slotStack);

        org.mockito.Mockito.doAnswer(invocation -> {
            int s = invocation.getArgument(0);
            ItemStack value = invocation.getArgument(1);
            when(inventory.getItem(s)).thenReturn(value);
            return null;
        }).when(inventory).setItem(anyInt(), any(ItemStack.class));

        return new Fixture(player, inventory, menu, level, gameMode, cooldowns, slotStack, heldStack);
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

    private record Fixture(
        ServerPlayer player,
        Inventory inventory,
        InventoryMenu menu,
        ServerLevel level,
        ServerPlayerGameMode gameMode,
        ItemCooldowns cooldowns,
        ItemStack slotStack,
        ItemStack heldStack
    ) {
    }
}
