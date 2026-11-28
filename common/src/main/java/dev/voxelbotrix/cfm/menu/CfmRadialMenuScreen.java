package dev.voxelbotrix.cfm.menu;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.voxelbotrix.cfm.action.ActionDispatchResult;
import dev.voxelbotrix.cfm.action.ActionDispatcher;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.builtin.ItemStackSnapshot;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import dev.voxelbotrix.cfm.mixin.GuiGraphicsAccessor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class CfmRadialMenuScreen extends Screen {
    private static final String ROOT_CATEGORY = "main";
    private static final long POP_ANIMATION_NANOS = 140_000_000L;
    private static final float CENTER_HUB_RING_MARGIN_PX = 6.0f;
    private static final ActionDispatcher ACTION_DISPATCHER = new ActionDispatcher();

    private final MenuActivationState.Mode activationMode;
    private final String profileBadge;
    private final Callbacks callbacks;
    private final Deque<String> categoryStack = new ArrayDeque<>();

    private List<MenuEntry> currentEntries;
    private RadialMenuLayout layout;
    private int lastLayoutWidth = -1;
    private int lastLayoutHeight = -1;
    private int lastLayoutEntryCount = -1;
    private int hoveredSector = -1;
    private long popStartNanos;
    private boolean closedNotified;

    public record Callbacks(
        Runnable onClosed,
        Consumer<String> onSwitchSide,
        Consumer<String> onRequestAdd,
        BiConsumer<String, Integer> onRequestEdit,
        Consumer<String> onRequestEditor,
        Consumer<ActionDispatchResult> onActionResult,
        Function<String, List<MenuEntry>> entriesForCategory,
        BooleanSupplier isEditModifierHeld,
        Predicate<Integer> isOpenMenuKey,
        Predicate<Integer> isOpenMenuMouseButton,
        Predicate<Integer> isSwitchSideKey,
        Predicate<Integer> isOpenEditorKey,
        Supplier<String> editModifierName
    ) {
        public Callbacks(
            Runnable onClosed,
            Consumer<String> onSwitchSide,
            Consumer<String> onRequestAdd,
            BiConsumer<String, Integer> onRequestEdit,
            Consumer<String> onRequestEditor,
            Consumer<ActionDispatchResult> onActionResult,
            Function<String, List<MenuEntry>> entriesForCategory,
            BooleanSupplier isEditModifierHeld,
            Predicate<Integer> isOpenMenuKey,
            Predicate<Integer> isOpenMenuMouseButton,
            Predicate<Integer> isSwitchSideKey,
            Predicate<Integer> isOpenEditorKey
        ) {
            this(
                onClosed,
                onSwitchSide,
                onRequestAdd,
                onRequestEdit,
                onRequestEditor,
                onActionResult,
                entriesForCategory,
                isEditModifierHeld,
                isOpenMenuKey,
                isOpenMenuMouseButton,
                isSwitchSideKey,
                isOpenEditorKey,
                () -> "Shift"
            );
        }
    }

    public CfmRadialMenuScreen(
        List<MenuEntry> rootEntries,
        MenuActivationState.Mode activationMode,
        String rootCategory,
        String profileBadge,
        Callbacks callbacks
    ) {
        super(Component.translatable("cfm.settings.tab.general"));
        this.activationMode = Objects.requireNonNull(activationMode, "activationMode");
        this.profileBadge = profileBadge == null ? "" : profileBadge;
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
        String normalizedRoot = rootCategory == null || rootCategory.isBlank() ? ROOT_CATEGORY : rootCategory;
        this.categoryStack.push(normalizedRoot);
        this.currentEntries = rootEntries == null ? List.of() : List.copyOf(rootEntries);
        this.popStartNanos = System.nanoTime();
    }

    public MenuActivationState.Mode activationMode() {
        return activationMode;
    }

    public String currentCategory() {
        return categoryStack.isEmpty() ? ROOT_CATEGORY : categoryStack.peek();
    }

    public void closeFromHoldRelease() {
        closeQuietly("hold_release");
    }

    public void closeQuietly(String reason) {
        String traceId = TraceIds.newTraceId();
        notifyClosedOnce(traceId, reason);
        if (minecraft != null && minecraft.screen == this) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void removed() {
        super.removed();
        notifyClosedOnce(TraceIds.newTraceId(), "screen_removed");
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            closeQuietly("escape");
            return true;
        }
        if (callbacks.isSwitchSideKey().test(key)) {
            String category = currentCategory();
            notifyClosedOnce(TraceIds.newTraceId(), "switch_side");
            if (minecraft != null && minecraft.screen == this) {
                minecraft.setScreen(null);
            }
            callbacks.onSwitchSide().accept(category);
            return true;
        }
        if (callbacks.isOpenEditorKey().test(key)) {
            String category = currentCategory();
            closeQuietly("open_editor");
            callbacks.onRequestEditor().accept(category);
            return true;
        }
        if (activationMode == MenuActivationState.Mode.TOGGLE && callbacks.isOpenMenuKey().test(key)) {
            closeQuietly("toggle");
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        int button = event.button();
        if (activationMode == MenuActivationState.Mode.TOGGLE && callbacks.isOpenMenuMouseButton().test(button)) {
            closeQuietly("toggle_mouse");
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (navigateBack()) {
                return true;
            }
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, isDoubleClick);
        }

        ensureLayout(width, height);
        int clickedSector = layout.sectorAtPoint(event.x(), event.y());
        if (clickedSector < 0 || clickedSector >= layout.sideCount()) {
            return true;
        }

        RadialMenuLayout.Sector sector = layout.sector(clickedSector);
        String category = currentCategory();

        if (sector.kind() == RadialMenuLayout.SlotKind.ADD_ACTION) {
            closeQuietly("open_add");
            callbacks.onRequestAdd().accept(category);
            return true;
        }
        if (sector.kind() != RadialMenuLayout.SlotKind.ENTRY) {
            return true;
        }
        int entryIndex = sector.entryIndex();
        if (entryIndex < 0 || entryIndex >= currentEntries.size()) {
            return true;
        }

        boolean editModifierHeld = callbacks.isEditModifierHeld().getAsBoolean();
        if (editModifierHeld) {
            closeQuietly("open_edit");
            callbacks.onRequestEdit().accept(category, entryIndex);
            return true;
        }

        MenuEntry target = currentEntries.get(entryIndex);
        if (target.isCategory()) {
            navigateToCategory(target.targetCategory());
            return true;
        }

        executeEntry(target);
        return true;
    }

    private void executeEntry(MenuEntry target) {
        boolean closeAfterExecute = activationMode != MenuActivationState.Mode.HOLD;
        String traceId = TraceIds.newTraceId();

        if (!target.isAvailable()) {
            if (closeAfterExecute) {
                closeQuietly("action_unavailable");
            }
            callbacks.onActionResult().accept(new ActionDispatchResult(
                ActionOutcome.UNAVAILABLE,
                target.availability().reasonCode(),
                traceId
            ));
            return;
        }

        if (closeAfterExecute) {
            closeQuietly("action_click");
        }
        ActionDispatchResult result = ACTION_DISPATCHER.dispatch(target, traceId);
        callbacks.onActionResult().accept(result);
    }

    private boolean navigateToCategory(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return false;
        }
        List<MenuEntry> nextEntries = callbacks.entriesForCategory().apply(categoryName);
        categoryStack.push(categoryName);
        currentEntries = nextEntries == null ? List.of() : List.copyOf(nextEntries);
        layout = null;
        hoveredSector = -1;
        popStartNanos = System.nanoTime();
        CfmLog.LOGGER.debug(
            "event=menu.radial.category.entered trace_id={} module=menu class=CfmRadialMenuScreen method=navigateToCategory depth={} entry_count={} status=success",
            TraceIds.newTraceId(),
            categoryStack.size(),
            currentEntries.size()
        );
        return true;
    }

    private boolean navigateBack() {
        if (categoryStack.size() <= 1) {
            return false;
        }
        categoryStack.pop();
        String parent = currentCategory();
        List<MenuEntry> parentEntries = callbacks.entriesForCategory().apply(parent);
        currentEntries = parentEntries == null ? List.of() : List.copyOf(parentEntries);
        layout = null;
        hoveredSector = -1;
        popStartNanos = System.nanoTime();
        CfmLog.LOGGER.debug(
            "event=menu.radial.category.back trace_id={} module=menu class=CfmRadialMenuScreen method=navigateBack depth={} entry_count={} status=success",
            TraceIds.newTraceId(),
            categoryStack.size(),
            currentEntries.size()
        );
        return true;
    }

    private void ensureLayout(int viewWidth, int viewHeight) {
        if (layout == null
            || lastLayoutWidth != viewWidth
            || lastLayoutHeight != viewHeight
            || lastLayoutEntryCount != currentEntries.size()) {
            layout = new RadialMenuLayout(viewWidth, viewHeight, currentEntries.size());
            lastLayoutWidth = viewWidth;
            lastLayoutHeight = viewHeight;
            lastLayoutEntryCount = currentEntries.size();
        }
    }

    private float currentPopScale() {
        if (popStartNanos == 0L) {
            return 1.0f;
        }
        long elapsed = Math.max(0L, System.nanoTime() - popStartNanos);
        if (elapsed >= POP_ANIMATION_NANOS) {
            popStartNanos = 0L;
            return 1.0f;
        }
        double t = (double) elapsed / POP_ANIMATION_NANOS;
        double inv = 1.0 - t;
        double eased = 1.0 - inv * inv * inv;
        return (float) (0.84 + 0.16 * eased);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (minecraft == null || minecraft.level == null || minecraft.options.hideGui) {
            return;
        }
        int viewWidth = guiGraphics.guiWidth();
        int viewHeight = guiGraphics.guiHeight();
        ensureLayout(viewWidth, viewHeight);
        hoveredSector = layout.sectorAtPoint(mouseX, mouseY);

        boolean editModifierHeld = callbacks.isEditModifierHeld().getAsBoolean();
        float popScale = currentPopScale();

        ((GuiGraphicsAccessor) guiGraphics).cfm$getGuiRenderState().submitGuiElement(new RadialRingRenderState(
            RenderPipelines.GUI,
            TextureSetup.noTexture(),
            new Matrix3x2f(guiGraphics.pose()),
            layout,
            currentEntries,
            hoveredSector,
            editModifierHeld,
            popScale,
            new ScreenRectangle(0, 0, viewWidth, viewHeight)
        ));

        renderPolygonLines(guiGraphics, editModifierHeld, popScale);
        renderSectorContents(guiGraphics, font, popScale);
        renderCenterHub(guiGraphics, font, editModifierHeld);
        renderHeaderBar(guiGraphics, font, viewWidth);
        renderKeyHintBar(guiGraphics, font, viewWidth, viewHeight);
    }

    private void renderPolygonLines(GuiGraphics guiGraphics, boolean editModifierHeld, float popScale) {
        for (int index = 0; index < layout.sideCount(); index++) {
            if (index == hoveredSector) {
                continue;
            }
            RadialMenuLayout.Sector sector = layout.sector(index);
            RadialMenuLayout.SectorQuad quad = layout.quadForSector(index, false, popScale);
            int borderColor = sector.kind() == RadialMenuLayout.SlotKind.ADD_ACTION
                ? CfmTheme.ACCENT_CYAN_DIM
                : (sector.kind() == RadialMenuLayout.SlotKind.EMPTY ? 0x3594A3B8 : CfmTheme.BORDER_SUBTLE);
            drawQuadOutline(guiGraphics, quad, 1.2f, borderColor);
        }

        if (hoveredSector >= 0 && hoveredSector < layout.sideCount()) {
            RadialMenuLayout.Sector sector = layout.sector(hoveredSector);
            RadialMenuLayout.SectorQuad quad = layout.quadForSector(hoveredSector, true, popScale);
            int accent = resolveSectorAccent(sector, editModifierHeld);
            drawQuadOutline(guiGraphics, quad, 2.2f, accent);
        }
    }

    private void drawQuadOutline(GuiGraphics guiGraphics, RadialMenuLayout.SectorQuad quad, float thickness, int color) {
        CfmTheme.drawLineSegment(guiGraphics, quad.outerStart().x(), quad.outerStart().y(), quad.outerEnd().x(), quad.outerEnd().y(), thickness, color);
        CfmTheme.drawLineSegment(guiGraphics, quad.innerStart().x(), quad.innerStart().y(), quad.innerEnd().x(), quad.innerEnd().y(), thickness, color);
        CfmTheme.drawLineSegment(guiGraphics, quad.innerStart().x(), quad.innerStart().y(), quad.outerStart().x(), quad.outerStart().y(), thickness, color);
        CfmTheme.drawLineSegment(guiGraphics, quad.innerEnd().x(), quad.innerEnd().y(), quad.outerEnd().x(), quad.outerEnd().y(), thickness, color);
    }

    private void renderSectorContents(GuiGraphics guiGraphics, Font font, float popScale) {
        float cx = layout.centerX();
        float cy = layout.centerY();

        for (int index = 0; index < layout.sideCount(); index++) {
            RadialMenuLayout.Sector sector = layout.sector(index);
            boolean hovered = index == hoveredSector;
            float radialBoost = hovered ? 1.03f : 1.0f;
            float scaledX = cx + (sector.iconCenterX() - cx) * popScale * radialBoost;
            float scaledY = cy + (sector.iconCenterY() - cy) * popScale * radialBoost;
            int ix = Math.round(scaledX);
            int iy = Math.round(scaledY);

            switch (sector.kind()) {
                case ADD_ACTION -> {
                    int plusColor = hovered ? CfmTheme.TEXT_PRIMARY : CfmTheme.ACCENT_CYAN;
                    int px = ix - font.width("+") / 2;
                    int py = iy - font.lineHeight / 2;
                    guiGraphics.drawString(font, "+", px, py, plusColor, true);
                }
                case EMPTY -> {
                    guiGraphics.fill(RenderPipelines.GUI, ix - 1, iy - 1, ix + 1, iy + 1, 0x6094A3B8);
                }
                case ENTRY -> {
                    if (sector.entryIndex() >= 0 && sector.entryIndex() < currentEntries.size()) {
                        MenuEntry entry = currentEntries.get(sector.entryIndex());
                        renderEntryIconAt(guiGraphics, font, entry, ix, iy);
                    }
                }
            }
        }
    }

    private void renderEntryIconAt(GuiGraphics guiGraphics, Font font, MenuEntry entry, int centerX, int centerY) {
        ItemStack iconStack = ItemStackSnapshot.resolveDisplayStack(entry.iconId(), entry.iconData());
        if (!iconStack.isEmpty()) {
            guiGraphics.renderFakeItem(iconStack, centerX - 8, centerY - 8);
            return;
        }
        String glyph = entry.isCategory() ? "+" : (!entry.isAvailable() ? "!" : entry.label().substring(0, 1).toUpperCase());
        int gx = centerX - font.width(glyph) / 2;
        int gy = centerY - font.lineHeight / 2;
        int color = !entry.isAvailable()
            ? CfmTheme.ACCENT_RED
            : (entry.isCategory() ? CfmTheme.ACCENT_AMBER : CfmTheme.actionTypeAccent(entry.actionType()));
        guiGraphics.drawString(font, glyph, gx, gy, color, true);
    }

    private void renderCenterHub(GuiGraphics guiGraphics, Font font, boolean editModifierHeld) {
        int cx = Math.round(layout.centerX());
        int cy = Math.round(layout.centerY());

        String titleLine;
        String subtitleLine = "";
        int titleColor = CfmTheme.TEXT_PRIMARY;
        int subtitleColor = CfmTheme.TEXT_MUTED;
        String badgeTag = "";
        int badgeAccent = CfmTheme.ACCENT_CYAN;

        if (hoveredSector >= 0 && hoveredSector < layout.sideCount()) {
            RadialMenuLayout.Sector sector = layout.sector(hoveredSector);
            if (sector.kind() == RadialMenuLayout.SlotKind.ADD_ACTION) {
                titleLine = Component.translatable("cfm.menu.add_slot_title").getString();
                badgeTag = "NEW";
                badgeAccent = CfmTheme.ACCENT_CYAN;
            } else if (sector.kind() == RadialMenuLayout.SlotKind.ENTRY
                && sector.entryIndex() >= 0
                && sector.entryIndex() < currentEntries.size()) {
                MenuEntry entry = currentEntries.get(sector.entryIndex());
                boolean available = entry.isAvailable();
                titleLine = entry.isCategory() ? entry.label() + " ›" : entry.label();
                if (!available && !editModifierHeld) {
                    String reason = entry.availability().reasonMessage();
                    subtitleLine = reason.isBlank() ? entry.availability().reasonCode() : reason;
                    subtitleColor = CfmTheme.TEXT_ERROR;
                }
                badgeTag = editModifierHeld ? "EDIT" : CfmTheme.actionTypeTag(entry.actionType());
                badgeAccent = editModifierHeld
                    ? CfmTheme.ACCENT_AMBER
                    : (!available
                        ? CfmTheme.ACCENT_RED
                        : (entry.isCategory() ? CfmTheme.ACCENT_AMBER : CfmTheme.actionTypeAccent(entry.actionType())));
                titleColor = available || editModifierHeld ? CfmTheme.TEXT_PRIMARY : CfmTheme.TEXT_ERROR;
            } else {
                titleLine = currentCategory();
                subtitleLine = currentEntries.size() + "/" + RadialMenuLayout.MAX_SIDES;
            }
        } else {
            titleLine = currentCategory();
            subtitleLine = currentEntries.size() + "/" + RadialMenuLayout.MAX_SIDES;
        }

        boolean hasBadge = !badgeTag.isEmpty();
        boolean hasSubtitle = !subtitleLine.isEmpty();
        int badgeHeight = font.lineHeight + 4;
        int panelH = 10 + (hasBadge ? badgeHeight + 4 : 0) + font.lineHeight + (hasSubtitle ? font.lineHeight + 3 : 0);

        int maxPanelW = Math.max(48, (int) Math.floor(layout.maxInscribedBoxWidth(panelH, CENTER_HUB_RING_MARGIN_PX)));
        int maxTextW = Math.max(24, maxPanelW - 14);
        int badgeW = hasBadge ? font.width(badgeTag) + 8 : 0;
        int desiredTitleW = Math.min(font.width(titleLine), maxTextW);
        int desiredSubW = hasSubtitle ? Math.min(font.width(subtitleLine), maxTextW) : 0;
        int contentW = Math.max(badgeW, Math.max(desiredTitleW, desiredSubW));
        int panelW = Math.min(maxPanelW, Math.max(58, contentW + 14));
        int panelX = cx - panelW / 2;
        int panelY = cy - panelH / 2;

        CfmTheme.drawPanel(
            guiGraphics,
            panelX,
            panelY,
            panelW,
            panelH,
            0xDD0B121C,
            hasBadge ? CfmTheme.withAlpha(badgeAccent, 0.75f) : CfmTheme.BORDER_SUBTLE
        );

        int cursorY = panelY + 5;
        if (hasBadge) {
            CfmTheme.drawBadge(guiGraphics, font, badgeTag, cx - badgeW / 2, cursorY, 0xCC0A121C, CfmTheme.withAlpha(badgeAccent, 0.7f), badgeAccent);
            cursorY += badgeHeight + 4;
        }

        int titleDrawW = Math.min(font.width(titleLine), maxTextW);
        int titleX = cx - titleDrawW / 2;
        CfmTheme.drawMarqueeText(guiGraphics, font, titleLine, titleX, cursorY, maxTextW, titleColor, true);

        if (hasSubtitle) {
            cursorY += font.lineHeight + 3;
            String clippedSub = font.plainSubstrByWidth(subtitleLine, maxTextW);
            guiGraphics.drawString(font, clippedSub, cx - font.width(clippedSub) / 2, cursorY, subtitleColor, false);
        }
    }

    private void renderHeaderBar(GuiGraphics guiGraphics, Font font, int viewWidth) {
        String modeLabel = Component.translatable(
            activationMode == MenuActivationState.Mode.HOLD ? "cfm.menu.mode_hold" : "cfm.menu.mode_toggle"
        ).getString();
        String breadcrumb = buildBreadcrumb();
        String counter = Math.min(currentEntries.size(), RadialMenuLayout.MAX_SIDES) + "/" + RadialMenuLayout.MAX_SIDES;
        String metaLine = (profileBadge.isBlank() ? "" : profileBadge + " · ") + breadcrumb + " · " + counter;

        int modeColor = activationMode == MenuActivationState.Mode.HOLD ? CfmTheme.ACCENT_AMBER : CfmTheme.ACCENT_GREEN;
        int fixedPrefixW = 10 + font.width("CFM") + 8 + font.width(modeLabel) + 14;
        int maxBarW = Math.max(130, Math.min(340, viewWidth - 24));
        String clippedMeta = font.plainSubstrByWidth(metaLine, Math.max(24, maxBarW - fixedPrefixW - 10));
        int barWidth = Math.min(maxBarW, fixedPrefixW + font.width(clippedMeta) + 10);
        int barHeight = 22;
        int barY = 10;
        int barX = Math.max(12, (viewWidth - barWidth) / 2);

        CfmTheme.drawPanel(guiGraphics, barX, barY, barWidth, barHeight, CfmTheme.PANEL_HEADER_BG, CfmTheme.BORDER_SUBTLE);
        guiGraphics.fill(RenderPipelines.GUI, barX, barY + 1, barX + 2, barY + barHeight - 1, CfmTheme.ACCENT_CYAN);

        int cursorX = barX + 8;
        guiGraphics.drawString(font, "CFM", cursorX, barY + 7, CfmTheme.ACCENT_CYAN, true);
        cursorX += font.width("CFM") + 6;
        guiGraphics.drawString(font, modeLabel, cursorX, barY + 7, modeColor, false);
        cursorX += font.width(modeLabel) + 6;
        guiGraphics.fill(RenderPipelines.GUI, cursorX, barY + 5, cursorX + 1, barY + barHeight - 5, CfmTheme.BORDER_SUBTLE);
        cursorX += 6;
        guiGraphics.drawString(font, clippedMeta, cursorX, barY + 7, CfmTheme.TEXT_SECONDARY, false);
    }

    private void renderKeyHintBar(GuiGraphics guiGraphics, Font font, int viewWidth, int viewHeight) {
        String editKeyName = callbacks.editModifierName() != null ? callbacks.editModifierName().get() : "";
        String rawHelp;
        if (editKeyName == null || editKeyName.isBlank()) {
            String helpKey = categoryStack.size() > 1
                ? "cfm.menu.help_radial_subcategory_no_edit"
                : "cfm.menu.help_radial_no_edit";
            rawHelp = Component.translatable(helpKey).getString();
        } else {
            String helpKey = categoryStack.size() > 1
                ? "cfm.menu.help_radial_subcategory"
                : "cfm.menu.help_radial";
            rawHelp = Component.translatable(helpKey, editKeyName).getString();
        }
        String helpText = font.plainSubstrByWidth(rawHelp, Math.max(40, viewWidth - 28));
        int barWidth = font.width(helpText) + 18;
        int barHeight = 18;
        int barX = Math.max(4, (viewWidth - barWidth) / 2);
        int bottomOffset = viewHeight > 180 ? 44 : 10;
        int barY = Math.max(4, viewHeight - barHeight - bottomOffset);

        CfmTheme.drawPanel(guiGraphics, barX, barY, barWidth, barHeight, 0xCC0B111B, CfmTheme.BORDER_SUBTLE);
        guiGraphics.drawString(font, helpText, barX + 9, barY + 5, CfmTheme.TEXT_SECONDARY, false);
    }

    private int resolveSectorAccent(RadialMenuLayout.Sector sector, boolean editModifierHeld) {
        if (sector.kind() == RadialMenuLayout.SlotKind.ADD_ACTION) {
            return CfmTheme.ACCENT_CYAN;
        }
        if (sector.kind() == RadialMenuLayout.SlotKind.ENTRY
            && sector.entryIndex() >= 0
            && sector.entryIndex() < currentEntries.size()) {
            MenuEntry entry = currentEntries.get(sector.entryIndex());
            if (editModifierHeld) {
                return CfmTheme.ACCENT_AMBER;
            }
            if (!entry.isAvailable()) {
                return CfmTheme.ACCENT_RED;
            }
            return entry.isCategory() ? CfmTheme.ACCENT_AMBER : CfmTheme.ACCENT_CYAN;
        }
        return CfmTheme.BORDER_STRONG;
    }

    private String buildBreadcrumb() {
        List<String> parts = categoryStack.stream().toList().reversed();
        return String.join(" › ", parts);
    }

    private void notifyClosedOnce(String traceId, String reason) {
        if (closedNotified) {
            return;
        }
        closedNotified = true;
        callbacks.onClosed().run();
        CfmLog.LOGGER.info(
            "event=menu.radial.close trace_id={} module=menu class=CfmRadialMenuScreen method=notifyClosedOnce reason={} status=success",
            traceId,
            reason
        );
    }

    private record RadialRingRenderState(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        Matrix3x2f pose,
        RadialMenuLayout layout,
        List<MenuEntry> entries,
        int hoveredSector,
        boolean editModifierHeld,
        float popScale,
        ScreenRectangle bounds
    ) implements GuiElementRenderState {
        @Override
        public ScreenRectangle scissorArea() {
            return null;
        }

        @Override
        public void buildVertices(VertexConsumer vertexConsumer) {
            for (int index = 0; index < layout.sideCount(); index++) {
                if (index == hoveredSector) {
                    continue;
                }
                emitSector(vertexConsumer, index, false);
            }
            if (hoveredSector >= 0 && hoveredSector < layout.sideCount()) {
                emitSector(vertexConsumer, hoveredSector, true);
            }
        }

        private void emitSector(VertexConsumer vertexConsumer, int index, boolean hovered) {
            RadialMenuLayout.Sector sector = layout.sector(index);
            RadialMenuLayout.SectorQuad quad = layout.quadForSector(index, hovered, popScale);
            int argb = resolveFillColor(sector, hovered);
            int a = (argb >>> 24) & 0xFF;
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;

            vertexConsumer.addVertexWith2DPose(pose, quad.outerStart().x(), quad.outerStart().y()).setColor(r, g, b, a);
            vertexConsumer.addVertexWith2DPose(pose, quad.innerStart().x(), quad.innerStart().y()).setColor(r, g, b, a);
            vertexConsumer.addVertexWith2DPose(pose, quad.innerEnd().x(), quad.innerEnd().y()).setColor(r, g, b, a);
            vertexConsumer.addVertexWith2DPose(pose, quad.outerEnd().x(), quad.outerEnd().y()).setColor(r, g, b, a);
        }

        private int resolveFillColor(RadialMenuLayout.Sector sector, boolean hovered) {
            return switch (sector.kind()) {
                case ADD_ACTION -> hovered ? 0xF212324A : 0xD80D1B2A;
                case EMPTY -> hovered ? 0xB0121B28 : 0x900A1018;
                case ENTRY -> {
                    boolean available = sector.entryIndex() >= 0
                        && sector.entryIndex() < entries.size()
                        && entries.get(sector.entryIndex()).isAvailable();
                    if (!available && !editModifierHeld) {
                        yield hovered ? 0xF0351620 : CfmTheme.SURFACE_DISABLED;
                    }
                    if (hovered) {
                        yield editModifierHeld ? 0xF02B2212 : 0xF2142D46;
                    }
                    yield 0xDC101824;
                }
            };
        }
    }
}
