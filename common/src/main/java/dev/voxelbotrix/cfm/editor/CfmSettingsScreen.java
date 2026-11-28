package dev.voxelbotrix.cfm.editor;

import dev.voxelbotrix.cfm.config.CfmSettings;
import dev.voxelbotrix.cfm.config.ProfileStore;
import dev.voxelbotrix.cfm.menu.CfmTheme;
import dev.voxelbotrix.cfm.menu.MenuActivationState;
import dev.voxelbotrix.cfm.menu.MenuLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class CfmSettingsScreen extends Screen {
    private final Screen parent;
    private final Consumer<CfmSettings> onSave;
    private final Consumer<Screen> onOpenEditor;
    private final CfmSettingsScreenFactory.Keybinds keybinds;
    private final CfmSettingsScreenFactory.ProfileController profileController;

    private CfmSettings draft;
    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;

    public CfmSettingsScreen(
        Screen parent,
        CfmSettings initialSettings,
        Consumer<CfmSettings> onSave,
        Consumer<Screen> onOpenEditor,
        CfmSettingsScreenFactory.Keybinds keybinds,
        CfmSettingsScreenFactory.ProfileController profileController
    ) {
        super(Component.translatable("cfm.settings.title"));
        this.parent = parent;
        this.draft = initialSettings == null ? CfmSettings.DEFAULT : initialSettings;
        this.onSave = Objects.requireNonNull(onSave, "onSave");
        this.onOpenEditor = Objects.requireNonNull(onOpenEditor, "onOpenEditor");
        this.keybinds = Objects.requireNonNull(keybinds, "keybinds");
        this.profileController = Objects.requireNonNull(profileController, "profileController");
    }

    @Override
    protected void init() {
        clearWidgets();
        modalW = Math.min(360, width - 24);
        modalH = 344;
        modalX = (width - modalW) / 2;
        modalY = (height - modalH) / 2;

        int innerX = modalX + 16;
        int innerW = modalW - 32;
        int y = modalY + 38;

        int halfProfileW = (innerW - 8) / 2;
        String activeProfile = profileController.activeProfileName();
        addRenderableWidget(Button.builder(
            Component.translatable("cfm.settings.row_format", Component.translatable("cfm.settings.profile.load"), activeProfile),
            button -> {
                List<ProfileStore.NamedProfile> profiles = profileController.listProfiles();
                if (profiles.size() > 1) {
                    int idx = 0;
                    for (int i = 0; i < profiles.size(); i++) {
                        if (profiles.get(i).displayName().equalsIgnoreCase(activeProfile)) {
                            idx = i;
                            break;
                        }
                    }
                    String nextName = profiles.get((idx + 1) % profiles.size()).displayName();
                    profileController.loadProfile(nextName);
                    draft = draft.withActiveProfile(nextName);
                    init();
                }
            }
        ).bounds(innerX, y, halfProfileW, 20).build());

        addRenderableWidget(Button.builder(
            Component.translatable("cfm.settings.profile.save"),
            button -> {
                if (minecraft != null) {
                    minecraft.setScreen(new ProfileSaveScreen(this, name -> {
                        profileController.saveCurrentAs(name);
                        draft = draft.withActiveProfile(name);
                    }));
                }
            }
        ).bounds(innerX + halfProfileW + 8, y, innerW - halfProfileW - 8, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.activation_mode"),
                Component.translatable(draft.activationMode() == MenuActivationState.Mode.HOLD
                    ? "cfm.settings.activation_mode.hold"
                    : "cfm.settings.activation_mode.toggle")
            ),
            button -> {
                MenuActivationState.Mode next = draft.activationMode() == MenuActivationState.Mode.HOLD
                    ? MenuActivationState.Mode.TOGGLE
                    : MenuActivationState.Mode.HOLD;
                draft = draft.withActivationMode(next);
                init();
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.keybind.open_menu"),
                keybinds.openMenu().getTranslatedKeyMessage()
            ),
            button -> {
                if (minecraft != null) {
                    minecraft.setScreen(new KeybindCaptureScreen(
                        Component.translatable("cfm.settings.keybind.open_menu"),
                        keybinds.openMenu(),
                        () -> this
                    ));
                }
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.keybind.edit_modifier"),
                keybinds.editModifier().getTranslatedKeyMessage()
            ),
            button -> {
                if (minecraft != null) {
                    minecraft.setScreen(new KeybindCaptureScreen(
                        Component.translatable("cfm.settings.keybind.edit_modifier"),
                        keybinds.editModifier(),
                        () -> this
                    ));
                }
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.keybind.switch_side"),
                keybinds.switchSide().getTranslatedKeyMessage()
            ),
            button -> {
                if (minecraft != null) {
                    minecraft.setScreen(new KeybindCaptureScreen(
                        Component.translatable("cfm.settings.keybind.switch_side"),
                        keybinds.switchSide(),
                        () -> this
                    ));
                }
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.keybind.open_editor"),
                keybinds.openEditor().getTranslatedKeyMessage()
            ),
            button -> {
                if (minecraft != null) {
                    minecraft.setScreen(new KeybindCaptureScreen(
                        Component.translatable("cfm.settings.keybind.open_editor"),
                        keybinds.openEditor(),
                        () -> this
                    ));
                }
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.menu_side"),
                Component.translatable(switch (draft.side()) { case LEFT -> "cfm.settings.menu_side.left"; case CENTER -> "cfm.settings.menu_side.center"; case RIGHT -> "cfm.settings.menu_side.right"; })
            ),
            button -> {
                draft = draft.withSide(draft.side().next());
                init();
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.hide_mod_huds"),
                Component.translatable(draft.hideModHuds() ? "gui.yes" : "gui.no")
            ),
            button -> {
                draft = draft.withHideModHuds(!draft.hideModHuds());
                init();
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable(
                "cfm.settings.row_format",
                Component.translatable("cfm.settings.show_feedback"),
                Component.translatable(draft.showActionFeedback() ? "gui.yes" : "gui.no")
            ),
            button -> {
                draft = draft.withShowActionFeedback(!draft.showActionFeedback());
                init();
            }
        ).bounds(innerX, y, innerW, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(
            Component.translatable("cfm.settings.open_editor"),
            button -> onOpenEditor.accept(this)
        ).bounds(innerX, y, innerW, 20).build());

        int footerY = modalY + modalH - 30;
        int halfW = (innerW - 8) / 2;
        addRenderableWidget(Button.builder(
            Component.translatable("cfm.editor.cancel"),
            button -> onClose()
        ).bounds(innerX, footerY, halfW, 20).build());

        addRenderableWidget(Button.builder(
            Component.translatable("cfm.editor.save"),
            button -> {
                onSave.accept(draft);
                onClose();
            }
        ).bounds(innerX + halfW + 8, footerY, innerW - halfW - 8, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, width, height, CfmTheme.BACKDROP_DIM);
        CfmTheme.drawPanel(guiGraphics, modalX, modalY, modalW, modalH, CfmTheme.PANEL_BG, CfmTheme.BORDER_STRONG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + modalW - 1, modalY + 28, CfmTheme.PANEL_HEADER_BG);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 28, modalX + modalW - 1, modalY + 29, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, modalX + 1, modalY + 1, modalX + 4, modalY + 28, CfmTheme.ACCENT_CYAN);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int badgeW = CfmTheme.drawBadge(guiGraphics, font, "CFM", modalX + 12, modalY + 8, 0xCC112A3A, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
        guiGraphics.drawString(font, title, modalX + 18 + badgeW, modalY + 10, CfmTheme.TEXT_PRIMARY, true);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
