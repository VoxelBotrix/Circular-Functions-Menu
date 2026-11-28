package dev.voxelbotrix.cfm.fabric.compat;

import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Controller;
import dev.isxander.yacl3.api.LabelOption;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.api.controller.EnumControllerBuilder;
import dev.isxander.yacl3.api.utils.Dimension;
import dev.isxander.yacl3.gui.AbstractWidget;
import dev.isxander.yacl3.gui.YACLScreen;
import dev.isxander.yacl3.gui.controllers.ControllerWidget;
import dev.isxander.yacl3.gui.controllers.dropdown.AbstractDropdownController;
import dev.isxander.yacl3.gui.controllers.dropdown.AbstractDropdownControllerElement;
import dev.isxander.yacl3.gui.controllers.dropdown.DropdownStringController;
import dev.isxander.yacl3.gui.controllers.dropdown.DropdownStringControllerElement;
import dev.isxander.yacl3.gui.controllers.dropdown.DropdownWidget;
import dev.isxander.yacl3.gui.utils.GuiUtils;
import dev.voxelbotrix.cfm.config.CfmSettings;
import dev.voxelbotrix.cfm.config.ProfileStore;
import dev.voxelbotrix.cfm.editor.CfmSettingsScreenFactory;
import dev.voxelbotrix.cfm.editor.KeybindCaptureScreen;
import dev.voxelbotrix.cfm.menu.MenuActivationState;
import dev.voxelbotrix.cfm.menu.MenuLayout;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class YaclCfmSettingsScreen {
    public static final String MOD_ID = "yet_another_config_lib_v3";

    private static final int TAB_CONTROL = 2;
    private static final int OPAQUE_DROPDOWN_BG = 0xFF141820;

    private YaclCfmSettingsScreen() {
    }

    public static Screen create(
        Screen parent,
        Supplier<CfmSettings> settingsSupplier,
        Consumer<CfmSettings> onSave,
        Consumer<Screen> onOpenEditor,
        CfmSettingsScreenFactory.Keybinds keybinds,
        CfmSettingsScreenFactory.ProfileController profileController
    ) {
        CfmSettings initial = settingsSupplier.get() == null ? CfmSettings.DEFAULT : settingsSupplier.get();
        String initialProfile = profileController.activeProfileName();
        DraftSettings draft = new DraftSettings(initial, initialProfile);
        return buildScreen(parent, draft, onSave, onOpenEditor, keybinds, profileController);
    }

    private static Screen buildScreen(
        Screen parent,
        DraftSettings draft,
        Consumer<CfmSettings> onSave,
        Consumer<Screen> onOpenEditor,
        CfmSettingsScreenFactory.Keybinds keybinds,
        CfmSettingsScreenFactory.ProfileController profileController
    ) {
        Supplier<Screen> rebuildSelf = () -> buildScreen(
            parent,
            draft,
            onSave,
            onOpenEditor,
            keybinds,
            profileController
        );

        List<ProfileStore.NamedProfile> profiles = profileController.listProfiles();
        List<String> profileNames = profiles.stream()
            .map(ProfileStore.NamedProfile::displayName)
            .toList();
        if (profileNames.isEmpty()) {
            profileNames = List.of(ProfileStore.DEFAULT_PROFILE_NAME);
        }
        List<String> availableNames = profileNames;
        if (!draft.loadProfileTarget.isBlank()
            && availableNames.stream().noneMatch(name -> name.equalsIgnoreCase(draft.loadProfileTarget))) {
            draft.loadProfileTarget = "";
        }

        String contextLabel = profileController.activeContextLabel();
        Component activeStatusText = contextLabel == null || contextLabel.isBlank()
            ? Component.translatable(
                "cfm.settings.profile.active_summary",
                profileController.activeProfileName(),
                profileController.activeEntryCount()
            )
            : Component.translatable(
                "cfm.settings.profile.active_summary_scoped",
                profileController.activeProfileName(),
                contextLabel,
                profileController.activeEntryCount()
            );
        LabelOption activeStatusOption = LabelOption.create(activeStatusText);

        Option<String> loadProfileOption = Option.<String>createBuilder()
            .name(Component.translatable("cfm.settings.profile.load"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.profile.load.desc")))
            .binding(
                "",
                () -> draft.loadProfileTarget,
                value -> draft.loadProfileTarget = value
            )
            .customController(opt -> new OpaqueDropdownStringController(opt, availableNames, true, false))
            .build();

        Option<String> saveProfileOption = Option.<String>createBuilder()
            .name(Component.translatable("cfm.settings.profile.save"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.profile.save.desc")))
            .binding(
                "",
                () -> draft.saveProfileTarget,
                value -> draft.saveProfileTarget = value
            )
            .customController(opt -> new OpaqueDropdownStringController(opt, availableNames, true, true))
            .build();

        ButtonOption openEditorOption = ButtonOption.createBuilder()
            .name(Component.translatable("cfm.settings.open_editor"))
            .text(Component.translatable("cfm.settings.open_btn"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.open_editor.desc")))
            .action((yaclScreen, option) -> onOpenEditor.accept(yaclScreen))
            .build();

        ConfigCategory profilesCategory = ConfigCategory.createBuilder()
            .name(Component.translatable("cfm.settings.tab.profiles"))
            .tooltip(Component.translatable("cfm.settings.tab.profiles.desc"))
            .option(activeStatusOption)
            .option(loadProfileOption)
            .option(saveProfileOption)
            .option(openEditorOption)
            .build();

        Option<MenuLayout.Side> sideOption = Option.<MenuLayout.Side>createBuilder()
            .name(Component.translatable("cfm.settings.menu_side"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.menu_side.desc")))
            .binding(
                CfmSettings.DEFAULT.side(),
                () -> draft.side,
                value -> draft.side = value
            )
            .controller(opt -> EnumControllerBuilder.create(opt)
                .enumClass(MenuLayout.Side.class)
                .formatValue(side -> Component.translatable(switch (side) {
                    case LEFT -> "cfm.settings.menu_side.left";
                    case CENTER -> "cfm.settings.menu_side.center";
                    case RIGHT -> "cfm.settings.menu_side.right";
                })))
            .build();

        Option<Boolean> hideModHudsOption = Option.<Boolean>createBuilder()
            .name(Component.translatable("cfm.settings.hide_mod_huds"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.hide_mod_huds.desc")))
            .binding(
                CfmSettings.DEFAULT.hideModHuds(),
                () -> draft.hideModHuds,
                value -> draft.hideModHuds = value
            )
            .controller(opt -> BooleanControllerBuilder.create(opt).yesNoFormatter().coloured(true))
            .build();

        Option<Boolean> feedbackOption = Option.<Boolean>createBuilder()
            .name(Component.translatable("cfm.settings.show_feedback"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.show_feedback.desc")))
            .binding(
                CfmSettings.DEFAULT.showActionFeedback(),
                () -> draft.showActionFeedback,
                value -> draft.showActionFeedback = value
            )
            .controller(opt -> BooleanControllerBuilder.create(opt).yesNoFormatter().coloured(true))
            .build();

        ConfigCategory displayCategory = ConfigCategory.createBuilder()
            .name(Component.translatable("cfm.settings.tab.display"))
            .tooltip(Component.translatable("cfm.settings.group.display.desc"))
            .option(sideOption)
            .option(hideModHudsOption)
            .option(feedbackOption)
            .build();

        Option<MenuActivationState.Mode> openMenuAndModeOption = Option.<MenuActivationState.Mode>createBuilder()
            .name(Component.translatable("cfm.settings.keybind.open_menu"))
            .description(OptionDescription.of(Component.translatable("cfm.settings.keybind.open_menu_and_mode.desc")))
            .binding(
                CfmSettings.DEFAULT.activationMode(),
                () -> draft.activationMode,
                value -> draft.activationMode = value
            )
            .customController(opt -> new OpenMenuKeyAndModeController(opt, keybinds.openMenu(), rebuildSelf))
            .build();

        ButtonOption editModifierKeyOption = buildKeybindButton(
            "cfm.settings.keybind.edit_modifier",
            "cfm.settings.keybind.edit_modifier.desc",
            keybinds.editModifier(),
            rebuildSelf
        );

        ButtonOption switchSideKeyOption = buildKeybindButton(
            "cfm.settings.keybind.switch_side",
            "cfm.settings.keybind.switch_side.desc",
            keybinds.switchSide(),
            rebuildSelf
        );

        ButtonOption openEditorKeyOption = buildKeybindButton(
            "cfm.settings.keybind.open_editor",
            "cfm.settings.keybind.open_editor.desc",
            keybinds.openEditor(),
            rebuildSelf
        );

        ConfigCategory controlCategory = ConfigCategory.createBuilder()
            .name(Component.translatable("cfm.settings.tab.controls"))
            .tooltip(Component.translatable("cfm.settings.group.controls.desc"))
            .option(openMenuAndModeOption)
            .option(editModifierKeyOption)
            .option(switchSideKeyOption)
            .option(openEditorKeyOption)
            .build();

        return YetAnotherConfigLib.createBuilder()
            .title(Component.translatable("cfm.settings.title"))
            .category(profilesCategory)
            .category(displayCategory)
            .category(controlCategory)
            .save(() -> {
                String previousActive = draft.activeProfile;
                String saveTarget = draft.saveProfileTarget == null ? "" : draft.saveProfileTarget.trim();
                String loadTarget = draft.loadProfileTarget == null ? "" : draft.loadProfileTarget.trim();
                boolean profileSaved = !saveTarget.isBlank();
                boolean loadChanged = !loadTarget.isBlank()
                    && availableNames.stream().anyMatch(name -> name.equalsIgnoreCase(loadTarget))
                    && !loadTarget.equalsIgnoreCase(previousActive);

                if (profileSaved) {
                    profileController.saveCurrentAs(saveTarget);
                    draft.activeProfile = saveTarget;
                    draft.saveProfileTarget = "";
                    if (!loadChanged) {
                        draft.loadProfileTarget = saveTarget;
                    }
                }
                if (loadChanged) {
                    profileController.loadProfile(loadTarget);
                    draft.activeProfile = loadTarget;
                    draft.loadProfileTarget = loadTarget;
                }
                String settingsProfile = ProfileStore.isLocalCustomProfile(draft.activeProfile)
                    ? ProfileStore.DEFAULT_PROFILE_NAME
                    : draft.activeProfile;
                onSave.accept(draft.toSettings(settingsProfile));

                if (profileSaved || loadChanged) {
                    Minecraft minecraft = Minecraft.getInstance();
                    if (minecraft != null) {
                        minecraft.execute(() -> {
                            if (minecraft.screen instanceof YACLScreen) {
                                minecraft.setScreen(rebuildSelf.get());
                            }
                        });
                    }
                }
            })
            .build()
            .generateScreen(parent);
    }

    private static void selectTab(Screen screen, int tabIndex) {
        if (tabIndex > 0 && screen instanceof YACLScreen yaclScreen && yaclScreen.tabNavigationBar != null) {
            yaclScreen.tabNavigationBar.selectTab(tabIndex, false);
        }
    }

    private static ButtonOption buildKeybindButton(
        String nameKey,
        String descKey,
        KeyMapping mapping,
        Supplier<Screen> rebuildParent
    ) {
        Component label = Component.translatable(nameKey);
        return ButtonOption.createBuilder()
            .name(label)
            .text(mapping.getTranslatedKeyMessage())
            .description(OptionDescription.of(Component.translatable(descKey)))
            .action((yaclScreen, option) -> openKeybindCapture(label, mapping, rebuildParent))
            .build();
    }

    private static void openKeybindCapture(Component label, KeyMapping mapping, Supplier<Screen> rebuildParent) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            minecraft.setScreen(new KeybindCaptureScreen(
                label,
                mapping,
                rebuildParent,
                returned -> selectTab(returned, TAB_CONTROL)
            ));
        }
    }

    private static final class OpenMenuKeyAndModeController implements Controller<MenuActivationState.Mode> {
        private final Option<MenuActivationState.Mode> option;
        private final KeyMapping keyMapping;
        private final Supplier<Screen> rebuildParent;

        OpenMenuKeyAndModeController(
            Option<MenuActivationState.Mode> option,
            KeyMapping keyMapping,
            Supplier<Screen> rebuildParent
        ) {
            this.option = option;
            this.keyMapping = keyMapping;
            this.rebuildParent = rebuildParent;
        }

        @Override
        public Option<MenuActivationState.Mode> option() {
            return option;
        }

        @Override
        public Component formatValue() {
            MenuActivationState.Mode mode = option.pendingValue();
            return Component.translatable(
                mode == MenuActivationState.Mode.HOLD
                    ? "cfm.settings.activation_mode.hold"
                    : "cfm.settings.activation_mode.toggle"
            );
        }

        @Override
        public AbstractWidget provideWidget(YACLScreen screen, Dimension<Integer> widgetDimension) {
            return new OpenMenuKeyAndModeElement(this, screen, widgetDimension);
        }

        KeyMapping keyMapping() {
            return keyMapping;
        }

        void openKeybindEditor() {
            openKeybindCapture(option.name(), keyMapping, rebuildParent);
        }

        void toggleMode() {
            MenuActivationState.Mode next = option.pendingValue() == MenuActivationState.Mode.HOLD
                ? MenuActivationState.Mode.TOGGLE
                : MenuActivationState.Mode.HOLD;
            option.requestSet(next);
        }
    }

    private static final class OpenMenuKeyAndModeElement extends ControllerWidget<OpenMenuKeyAndModeController> {
        private static final int SEGMENT_GAP_PX = 4;

        OpenMenuKeyAndModeElement(
            OpenMenuKeyAndModeController control,
            YACLScreen screen,
            Dimension<Integer> dim
        ) {
            super(control, screen, dim);
        }

        @Override
        public boolean canReset() {
            return false;
        }

        @Override
        protected int getHoveredControlWidth() {
            return modeSegmentWidth(getDimension().width());
        }

        @Override
        public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float delta) {
            Dimension<Integer> dim = getDimension();
            int x1 = dim.x();
            int y1 = dim.y();
            int x2 = dim.xLimit();
            int y2 = dim.yLimit();
            int modeWidth = modeSegmentWidth(dim.width());
            int modeX1 = x2 - modeWidth;
            int keyX2 = Math.max(x1 + 20, modeX1 - SEGMENT_GAP_PX);

            boolean available = isAvailable();
            boolean keyHovered = available && isInside(mouseX, mouseY, x1, y1, keyX2, y2);
            boolean modeHovered = available && isInside(mouseX, mouseY, modeX1, y1, x2, y2);
            this.hovered = keyHovered || modeHovered;

            drawButtonRect(guiGraphics, x1, y1, keyX2, y2, keyHovered || focused, available);
            drawButtonRect(guiGraphics, modeX1, y1, x2, y2, modeHovered, available);

            int textY = getTextY();
            int textColor = getValueColor();
            int padX = getXPadding();

            Component keyText = control.keyMapping().getTranslatedKeyMessage();
            int keyTextWidth = textRenderer.width(keyText);
            int keyTextX = keyX2 - padX - keyTextWidth;
            int labelMaxW = Math.max(16, keyTextX - (x1 + padX) - 6);
            String clippedLabel = textRenderer.plainSubstrByWidth(control.option().name().getString(), labelMaxW);
            guiGraphics.drawString(textRenderer, clippedLabel, x1 + padX, textY, textColor, true);
            guiGraphics.drawString(textRenderer, keyText, keyTextX, textY, textColor, true);

            Component modeText = control.formatValue();
            int modeTextX = modeX1 + (modeWidth - textRenderer.width(modeText)) / 2;
            guiGraphics.drawString(textRenderer, modeText, modeTextX, textY, textColor, true);
        }

        @Override
        public boolean onMouseClicked(double mouseX, double mouseY, int button) {
            if (!isAvailable() || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                return false;
            }
            Dimension<Integer> dim = getDimension();
            int x1 = dim.x();
            int y1 = dim.y();
            int x2 = dim.xLimit();
            int y2 = dim.yLimit();
            int modeWidth = modeSegmentWidth(dim.width());
            int modeX1 = x2 - modeWidth;
            int keyX2 = Math.max(x1 + 20, modeX1 - SEGMENT_GAP_PX);

            if (isInside(mouseX, mouseY, modeX1, y1, x2, y2)) {
                playDownSound();
                control.toggleMode();
                return true;
            }
            if (isInside(mouseX, mouseY, x1, y1, keyX2, y2)) {
                playDownSound();
                control.openKeybindEditor();
                return true;
            }
            return false;
        }

        @Override
        public boolean onKeyPressed(int keyCode, int scanCode, int modifiers) {
            if (!focused || !isAvailable()) {
                return false;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                playDownSound();
                control.openKeybindEditor();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_SPACE) {
                playDownSound();
                control.toggleMode();
                return true;
            }
            return false;
        }

        @Override
        public boolean matchesSearch(String query) {
            if (super.matchesSearch(query)) {
                return true;
            }
            String lower = query.toLowerCase(Locale.ROOT);
            return "hold".contains(lower) || "toggle".contains(lower) || "activation".contains(lower);
        }

        private static int modeSegmentWidth(int totalWidth) {
            return Math.max(68, Math.min(96, totalWidth / 4));
        }

        private static boolean isInside(double px, double py, int x1, int y1, int x2, int y2) {
            return px >= x1 && px <= x2 && py >= y1 && py <= y2;
        }
    }

    private static final class OpaqueDropdownStringController extends DropdownStringController {
        OpaqueDropdownStringController(
            Option<String> option,
            List<String> allowedValues,
            boolean allowEmptyValue,
            boolean allowAnyValue
        ) {
            super(option, allowedValues, allowEmptyValue, allowAnyValue);
        }

        @Override
        public AbstractWidget provideWidget(YACLScreen screen, Dimension<Integer> widgetDimension) {
            return new OpaqueDropdownStringControllerElement(this, screen, widgetDimension);
        }
    }

    private static final class OpaqueDropdownStringControllerElement extends DropdownStringControllerElement {
        private final DropdownStringController opaqueController;

        OpaqueDropdownStringControllerElement(
            DropdownStringController controller,
            YACLScreen screen,
            Dimension<Integer> dim
        ) {
            super(controller, screen, dim);
            this.opaqueController = controller;
        }

        @Override
        public void createDropdownWidget() {
            dropdownVisible = true;
            dropdownWidget = new OpaqueDropdownWidget<>(opaqueController, screen, getDimension(), this);
            screen.addPopupControllerWidget(dropdownWidget);
        }
    }

    private static final class OpaqueDropdownWidget<T> extends DropdownWidget<T> {
        OpaqueDropdownWidget(
            AbstractDropdownController<T> controller,
            YACLScreen screen,
            Dimension<Integer> dim,
            AbstractDropdownControllerElement<T, ?> dropdownElement
        ) {
            super(controller, screen, dim, dropdownElement);
        }

        @Override
        public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float delta) {
            if (dropdownLength() == 0) {
                return;
            }
            GuiUtils.pushPose(guiGraphics);
            GuiUtils.translateZ(guiGraphics, 200.0f);
            guiGraphics.fill(
                RenderPipelines.GUI,
                dropdownDim.x(),
                dropdownDim.y(),
                dropdownDim.xLimit(),
                dropdownDim.yLimit(),
                OPAQUE_DROPDOWN_BG
            );
            GuiUtils.popPose(guiGraphics);
            super.render(guiGraphics, mouseX, mouseY, delta);
        }
    }

    private static final class DraftSettings {
        private MenuLayout.Side side;
        private boolean showActionFeedback;
        private MenuActivationState.Mode activationMode;
        private boolean hideModHuds;
        private String activeProfile;
        private String loadProfileTarget;
        private String saveProfileTarget = "";

        private DraftSettings(CfmSettings source, String activeProfile) {
            this.side = source.side();
            this.showActionFeedback = source.showActionFeedback();
            this.activationMode = source.activationMode();
            this.hideModHuds = source.hideModHuds();
            String resolved = activeProfile == null || activeProfile.isBlank()
                ? ProfileStore.DEFAULT_PROFILE_NAME
                : activeProfile.trim();
            this.activeProfile = resolved;
            this.loadProfileTarget = ProfileStore.isLocalCustomProfile(resolved) ? "" : resolved;
        }

        private CfmSettings toSettings(String resolvedActiveProfile) {
            return new CfmSettings(
                side,
                showActionFeedback,
                activationMode,
                hideModHuds,
                resolvedActiveProfile
            );
        }
    }
}
