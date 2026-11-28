package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.MinecraftTestBootstrap;
import dev.voxelbotrix.cfm.config.CfmSettings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class CfmSettingsScreenFactoryTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        MinecraftTestBootstrap.initialize();
    }

    @AfterEach
    void resetFactory() {
        CfmSettingsScreenFactory.resetExternalFactoryForTesting();
    }

    @Test
    void createsBuiltInSettingsScreenWhenNoExternalFactoryRegistered() {
        Minecraft minecraft = mock(Minecraft.class);
        try (MockedStatic<Minecraft> minecraftStatic = mockStatic(Minecraft.class)) {
            minecraftStatic.when(Minecraft::getInstance).thenReturn(minecraft);

            Screen screen = CfmSettingsScreenFactory.create(
                null,
                () -> CfmSettings.DEFAULT,
                updated -> { },
                parent -> { },
                mockKeybinds(),
                mock(CfmSettingsScreenFactory.ProfileController.class)
            );

            assertInstanceOf(CfmSettingsScreen.class, screen);
        }
    }

    @Test
    void delegatesToRegisteredExternalFactoryWhenNonNullScreenReturned() {
        Screen expected = mock(Screen.class);
        AtomicBoolean invoked = new AtomicBoolean(false);
        CfmSettingsScreenFactory.registerExternalFactory((parent, supplier, onSave, onOpenEditor, keybinds, controller) -> {
            invoked.set(true);
            return expected;
        });

        Screen actual = CfmSettingsScreenFactory.create(
            null,
            () -> CfmSettings.DEFAULT,
            updated -> { },
            parent -> { },
            mockKeybinds(),
            mock(CfmSettingsScreenFactory.ProfileController.class)
        );

        assertTrue(invoked.get());
        assertSame(expected, actual);
    }

    @Test
    void fallsBackToBuiltInSettingsScreenWhenExternalFactoryReturnsNull() {
        CfmSettingsScreenFactory.registerExternalFactory((parent, supplier, onSave, onOpenEditor, keybinds, controller) -> null);

        Minecraft minecraft = mock(Minecraft.class);
        try (MockedStatic<Minecraft> minecraftStatic = mockStatic(Minecraft.class)) {
            minecraftStatic.when(Minecraft::getInstance).thenReturn(minecraft);

            Screen actual = CfmSettingsScreenFactory.create(
                null,
                () -> CfmSettings.DEFAULT,
                updated -> { },
                parent -> { },
                mockKeybinds(),
                mock(CfmSettingsScreenFactory.ProfileController.class)
            );

            assertInstanceOf(CfmSettingsScreen.class, actual);
        }
    }

    @Test
    void rejectsNullExternalFactoryAndMissingRequiredArguments() {
        assertThrows(NullPointerException.class, () -> CfmSettingsScreenFactory.registerExternalFactory(null));
        assertThrows(NullPointerException.class, () -> CfmSettingsScreenFactory.create(
            null,
            null,
            updated -> { },
            parent -> { },
            mockKeybinds(),
            mock(CfmSettingsScreenFactory.ProfileController.class)
        ));
    }

    private static CfmSettingsScreenFactory.Keybinds mockKeybinds() {
        return new CfmSettingsScreenFactory.Keybinds(
            mock(KeyMapping.class),
            mock(KeyMapping.class),
            mock(KeyMapping.class),
            mock(KeyMapping.class)
        );
    }
}
