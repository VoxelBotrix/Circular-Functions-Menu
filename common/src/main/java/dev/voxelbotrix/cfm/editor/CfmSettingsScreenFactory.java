package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.config.CfmSettings;
import dev.voxelbotrix.cfm.config.ProfileStore;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class CfmSettingsScreenFactory {
    private static volatile ExternalFactory externalFactory;

    @FunctionalInterface
    public interface ExternalFactory {
        Screen create(
            Screen parent,
            Supplier<CfmSettings> settingsSupplier,
            Consumer<CfmSettings> onSave,
            Consumer<Screen> onOpenEditor,
            Keybinds keybinds,
            ProfileController profileController
        );
    }

    public record Keybinds(
        KeyMapping openMenu,
        KeyMapping editModifier,
        KeyMapping switchSide,
        KeyMapping openEditor
    ) {
        public Keybinds {
            Objects.requireNonNull(openMenu, "openMenu");
            Objects.requireNonNull(editModifier, "editModifier");
            Objects.requireNonNull(switchSide, "switchSide");
            Objects.requireNonNull(openEditor, "openEditor");
        }
    }

    public interface ProfileController {
        String activeProfileName();

        String activeContextLabel();

        int activeEntryCount();

        List<ProfileStore.NamedProfile> listProfiles();

        void saveCurrentAs(String profileName);

        void loadProfile(String profileName);

        void deleteProfile(String profileName);
    }

    private CfmSettingsScreenFactory() {
    }

    public static void registerExternalFactory(ExternalFactory factory) {
        externalFactory = Objects.requireNonNull(factory, "factory");
    }

    public static void resetExternalFactoryForTesting() {
        externalFactory = null;
    }

    public static Screen create(
        Screen parent,
        Supplier<CfmSettings> settingsSupplier,
        Consumer<CfmSettings> onSave,
        Consumer<Screen> onOpenEditor,
        Keybinds keybinds,
        ProfileController profileController
    ) {
        Objects.requireNonNull(settingsSupplier, "settingsSupplier");
        Objects.requireNonNull(onSave, "onSave");
        Objects.requireNonNull(onOpenEditor, "onOpenEditor");
        Objects.requireNonNull(keybinds, "keybinds");
        Objects.requireNonNull(profileController, "profileController");

        ExternalFactory factory = externalFactory;
        if (factory != null) {
            Screen external = factory.create(
                parent,
                settingsSupplier,
                onSave,
                onOpenEditor,
                keybinds,
                profileController
            );
            if (external != null) {
                return external;
            }
        }
        return new CfmSettingsScreen(
            parent,
            settingsSupplier.get(),
            onSave,
            onOpenEditor,
            keybinds,
            profileController
        );
    }
}
