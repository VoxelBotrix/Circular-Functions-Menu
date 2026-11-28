package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BuiltinActionsTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void commandNormalizesSlashesAndSubstitutesPlayerName() {
        assertEquals("gamemode creative", CommandAction.normalizeServerCommand("/gamemode creative"));
        assertEquals("/set stone", CommandAction.normalizeServerCommand("//set stone"));

        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        minecraft.player = player;
        setField(player, "connection", connection);
        when(player.getName()).thenReturn(Component.literal("Steve"));

        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            CommandAction command = new CommandAction("/tp @p 0 64 0", false, false);
            assertEquals(ActionOutcome.SUCCESS, command.execute("cfm-cmd-1"));
            verify(connection).sendCommand("tp Steve 0 64 0");
        }
    }

    @Test
    void commandClipboardCopiesWithoutSendingOverNetwork() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        KeyboardHandler keyboard = mock(KeyboardHandler.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        minecraft.player = player;
        setField(minecraft, "keyboardHandler", keyboard);
        setField(player, "connection", connection);
        when(player.getName()).thenReturn(Component.literal("Alex"));

        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            CommandAction command = new CommandAction("/say hi @p", true, false);
            assertEquals(ActionOutcome.SUCCESS, command.execute("cfm-cmd-2"));
            verify(keyboard).setClipboard("/say hi Alex");
            verify(connection, never()).sendCommand(any());
        }
    }

    @Test
    void commandChatModeSendsChatMessage() {
        Minecraft minecraft = mock(Minecraft.class);
        LocalPlayer player = mock(LocalPlayer.class);
        ClientPacketListener connection = mock(ClientPacketListener.class);
        minecraft.player = player;
        setField(player, "connection", connection);
        when(player.getName()).thenReturn(Component.literal("Steve"));

        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            CommandAction chatAction = new CommandAction("Hello @p!", false, true);
            assertEquals(ActionOutcome.SUCCESS, chatAction.execute("cfm-cmd-3"));
            verify(connection).sendChat("Hello Steve!");
        }
    }

    @Test
    void keybindDriverFiresClicksReleasesAndTogglesUnboundKeyMappings() {
        AtomicInteger clickCount = new AtomicInteger();
        KeybindDriver driver = new KeybindDriver(mapping -> clickCount.incrementAndGet());
        KeyMapping mapping = mock(KeyMapping.class);
        when(mapping.getName()).thenReturn("key.inventory");
        when(mapping.isUnbound()).thenReturn(true);

        driver.fireKey(mapping);
        verify(mapping).setDown(true);
        assertEquals(1, clickCount.get());
        driver.onClientTick();
        verify(mapping, never()).setDown(false);
        driver.onClientTick();
        verify(mapping).setDown(false);

        assertTrue(driver.toggleKey(mapping));
        assertTrue(driver.isToggled(mapping));
        assertEquals(2, clickCount.get());
        verify(mapping, times(2)).setDown(true);

        assertFalse(driver.toggleKey(mapping));
        assertFalse(driver.isToggled(mapping));
        assertEquals(2, clickCount.get());
        verify(mapping, times(2)).setDown(false);
    }

    @Test
    void keybindActionFiresUnboundKeyMappingByName() {
        AtomicInteger clickCount = new AtomicInteger();
        KeybindDriver driver = new KeybindDriver(mapping -> clickCount.incrementAndGet());
        KeyMapping unboundKey = mock(KeyMapping.class);
        when(unboundKey.getName()).thenReturn("key.mod.unbound_action");
        when(unboundKey.isUnbound()).thenReturn(true);

        Minecraft minecraft = mock(Minecraft.class);
        Options options = mock(Options.class);
        setField(options, "keyMappings", new KeyMapping[] { unboundKey });
        setField(minecraft, "options", options);

        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            KeybindAction action = new KeybindAction("key.mod.unbound_action", false, driver);
            assertEquals(ActionOutcome.SUCCESS, action.execute("cfm-key-unbound"));
            verify(unboundKey).setDown(true);
            assertEquals(1, clickCount.get());
        }
    }

    @Test
    void keybindActionReturnsUnavailableWhenMissing() {
        Minecraft minecraft = mock(Minecraft.class);
        Options options = mock(Options.class);
        setField(minecraft, "options", options);
        KeybindDriver driver = new KeybindDriver();

        try (MockedStatic<Minecraft> minecraftApi = mockStatic(Minecraft.class)) {
            minecraftApi.when(Minecraft::getInstance).thenReturn(minecraft);

            KeybindAction action = new KeybindAction("key.nonexistent", false, driver);
            assertEquals(ActionOutcome.UNAVAILABLE, action.execute("cfm-key-1"));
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
