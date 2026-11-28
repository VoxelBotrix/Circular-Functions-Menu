package dev.voxelbotrix.cfm.menu;

import dev.voxelbotrix.cfm.action.ActionDispatchResult;
import dev.voxelbotrix.cfm.action.ActionDispatcher;
import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.builtin.ItemStackSnapshot;
import dev.voxelbotrix.cfm.logging.CfmLog;
import dev.voxelbotrix.cfm.logging.TraceIds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class CfmMenuOverlay {
    private static final String ROOT_CATEGORY = "main";
    private static final int FOCUSED_CARD_MIN_WIDTH = 172;
    private static final int FOCUSED_CARD_MAX_WIDTH = 240;
    static final long CATEGORY_SLIDE_DURATION_NANOS = 180_000_000L;
    static final float ENTER_SLIDE_DISTANCE_PX = 52.0f;
    static final float BACK_SLIDE_DISTANCE_PX = 36.0f;
    private static final ActionDispatcher ACTION_DISPATCHER = new ActionDispatcher();

    private boolean active;
    private MenuActivationState.Mode activationMode = MenuActivationState.Mode.TOGGLE;
    private MenuLayout.Side side = MenuLayout.Side.LEFT;
    private String profileBadge = "";
    private Callbacks callbacks;
    private final Deque<String> categoryStack = new ArrayDeque<>();
    private final MenuFocusMemory focusMemory = new MenuFocusMemory();
    private MenuInteraction interaction = new MenuInteraction(List.of());
    private MenuLayout layout;
    private int lastLayoutWidth = -1;
    private int lastLayoutHeight = -1;
    private long categorySlideStartNanos;
    private float categorySlideStartOffsetPx;

    public record Callbacks(
        Runnable onClosed,
        Consumer<MenuLayout.Side> onSideChanged,
        Consumer<String> onRequestAdd,
        BiConsumer<String, Integer> onRequestEdit,
        Consumer<ActionDispatchResult> onActionResult,
        Function<String, List<MenuEntry>> entriesForCategory,
        BooleanSupplier isEditModifierHeld,
        Supplier<String> editModifierName
    ) {
        public Callbacks(
            Runnable onClosed,
            Consumer<MenuLayout.Side> onSideChanged,
            Consumer<String> onRequestAdd,
            BiConsumer<String, Integer> onRequestEdit,
            Consumer<ActionDispatchResult> onActionResult,
            Function<String, List<MenuEntry>> entriesForCategory,
            BooleanSupplier isEditModifierHeld
        ) {
            this(
                onClosed,
                onSideChanged,
                onRequestAdd,
                onRequestEdit,
                onActionResult,
                entriesForCategory,
                isEditModifierHeld,
                () -> "Shift"
            );
        }
    }

    public boolean isActive() {
        return active;
    }

    public MenuActivationState.Mode activationMode() {
        return activationMode;
    }

    public String currentCategory() {
        return categoryStack.isEmpty() ? ROOT_CATEGORY : categoryStack.peek();
    }

    public void open(
        List<MenuEntry> rootEntries,
        MenuActivationState.Mode mode,
        MenuLayout.Side initialSide,
        String rootCategory,
        String profileBadge,
        Callbacks callbacks
    ) {
        this.activationMode = Objects.requireNonNull(mode, "mode");
        this.side = initialSide == null ? MenuLayout.Side.LEFT : initialSide;
        this.profileBadge = profileBadge == null ? "" : profileBadge;
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
        String normalizedRoot = rootCategory == null || rootCategory.isBlank() ? ROOT_CATEGORY : rootCategory;
        List<MenuEntry> safeEntries = rootEntries == null ? List.of() : rootEntries;
        this.categoryStack.clear();
        this.categoryStack.push(normalizedRoot);
        int initialFocus = focusMemory.resolveInitialIndex(normalizedRoot, safeEntries);
        this.interaction = new MenuInteraction(safeEntries, initialFocus);
        this.layout = null;
        startCategorySlide(true, System.nanoTime());
        this.active = true;
    }

    public void close(String reason) {
        closeWithTrace(TraceIds.newTraceId(), reason);
    }

    public void closeFromHoldRelease() {
        if (!active) {
            return;
        }
        closeWithTrace(TraceIds.newTraceId(), "hold_release");
    }

    public void switchSide() {
        if (!active) {
            return;
        }
        side = side.opposite();
        layout = null;
        if (callbacks != null) {
            callbacks.onSideChanged().accept(side);
        }
        CfmLog.LOGGER.info(
            "event=menu.placement.changed trace_id={} module=menu class=CfmMenuOverlay method=switchSide side={} status=success",
            TraceIds.newTraceId(),
            side.name().toLowerCase()
        );
    }

    public boolean onMouseScroll(double verticalDelta) {
        if (!active) {
            return false;
        }
        if (interaction.scroll(verticalDelta)) {
            focusMemory.remember(currentCategory(), interaction);
            CfmLog.LOGGER.debug(
                "event=menu.focus.changed trace_id={} module=menu class=CfmMenuOverlay method=onMouseScroll focus_index={} add_slot={} status=success",
                TraceIds.newTraceId(),
                interaction.focusedIndex(),
                interaction.isFocusedAddSlot()
            );
        }
        return true;
    }

    public boolean onLeftClick(boolean editModifierHeld) {
        if (!active) {
            return false;
        }
        String category = currentCategory();
        if (interaction.isFocusedAddSlot()) {
            Callbacks currentCallbacks = callbacks;
            closeWithTrace(TraceIds.newTraceId(), "open_add");
            if (currentCallbacks != null) {
                currentCallbacks.onRequestAdd().accept(category);
            }
            return true;
        }

        Optional<MenuEntry> focusedEntry = interaction.focusedEntry();
        if (focusedEntry.isEmpty()) {
            return true;
        }
        int entryIndex = interaction.focusedIndex();
        if (editModifierHeld) {
            Callbacks currentCallbacks = callbacks;
            closeWithTrace(TraceIds.newTraceId(), "open_edit");
            if (currentCallbacks != null) {
                currentCallbacks.onRequestEdit().accept(category, entryIndex);
            }
            return true;
        }

        MenuEntry target = focusedEntry.get();
        if (target.isCategory()) {
            navigateToCategory(target.targetCategory());
            return true;
        }

        executeFocusedAction(target, "action_click");
        return true;
    }

    public boolean onRightClick() {
        if (!active) {
            return false;
        }
        return navigateBack();
    }

    private boolean navigateToCategory(String categoryName) {
        if (categoryName == null || categoryName.isBlank() || callbacks == null) {
            return false;
        }
        focusMemory.remember(currentCategory(), interaction);
        List<MenuEntry> targetEntries = callbacks.entriesForCategory().apply(categoryName);
        List<MenuEntry> safeEntries = targetEntries == null ? List.of() : targetEntries;
        categoryStack.push(categoryName);
        int initialFocus = focusMemory.resolveInitialIndex(categoryName, safeEntries);
        interaction = new MenuInteraction(safeEntries, initialFocus);
        startCategorySlide(true, System.nanoTime());
        CfmLog.LOGGER.debug(
            "event=menu.category.entered trace_id={} module=menu class=CfmMenuOverlay method=navigateToCategory depth={} entry_count={} status=success",
            TraceIds.newTraceId(),
            categoryStack.size(),
            interaction.entryCount()
        );
        return true;
    }

    private boolean navigateBack() {
        if (categoryStack.size() <= 1 || callbacks == null) {
            return false;
        }
        focusMemory.remember(currentCategory(), interaction);
        categoryStack.pop();
        String parent = categoryStack.peek();
        List<MenuEntry> parentEntries = callbacks.entriesForCategory().apply(parent);
        List<MenuEntry> safeParentEntries = parentEntries == null ? List.of() : parentEntries;
        int initialFocus = focusMemory.resolveInitialIndex(parent, safeParentEntries);
        interaction = new MenuInteraction(safeParentEntries, initialFocus);
        startCategorySlide(false, System.nanoTime());
        CfmLog.LOGGER.debug(
            "event=menu.category.back trace_id={} module=menu class=CfmMenuOverlay method=navigateBack depth={} entry_count={} status=success",
            TraceIds.newTraceId(),
            categoryStack.size(),
            interaction.entryCount()
        );
        return true;
    }

    void startCategorySlide(boolean enteringCategory, long nowNanos) {
        categorySlideStartNanos = nowNanos;
        float distance = enteringCategory ? ENTER_SLIDE_DISTANCE_PX : BACK_SLIDE_DISTANCE_PX;
        if (enteringCategory) {
            categorySlideStartOffsetPx = side == MenuLayout.Side.LEFT ? -distance : distance;
        } else {
            categorySlideStartOffsetPx = side == MenuLayout.Side.LEFT ? distance : -distance;
        }
    }

    float currentSlideOffsetPx(long nowNanos) {
        if (categorySlideStartNanos == 0L || categorySlideStartOffsetPx == 0.0f) {
            return 0.0f;
        }
        long elapsed = Math.max(0L, nowNanos - categorySlideStartNanos);
        if (elapsed >= CATEGORY_SLIDE_DURATION_NANOS) {
            categorySlideStartNanos = 0L;
            categorySlideStartOffsetPx = 0.0f;
            return 0.0f;
        }
        double progress = (double) elapsed / CATEGORY_SLIDE_DURATION_NANOS;
        double remaining = 1.0 - progress;
        double easedRemaining = remaining * remaining * remaining;
        return (float) (categorySlideStartOffsetPx * easedRemaining);
    }

    private void executeFocusedAction(MenuEntry target, String closeReasonName) {
        Callbacks currentCallbacks = callbacks;
        boolean closeAfterExecute = activationMode != MenuActivationState.Mode.HOLD;
        focusMemory.remember(currentCategory(), interaction);

        if (!target.isAvailable()) {
            String traceId = TraceIds.newTraceId();
            if (closeAfterExecute) {
                closeWithTrace(traceId, closeReasonName);
            }
            if (currentCallbacks != null) {
                currentCallbacks.onActionResult().accept(new ActionDispatchResult(
                    ActionOutcome.UNAVAILABLE,
                    target.availability().reasonCode(),
                    traceId
                ));
            }
            return;
        }

        MenuEntry executable = target;
        if (closeAfterExecute) {
            Optional<MenuEntry> claimedEntry = interaction.claimFocusedEntryForExecution();
            if (claimedEntry.isEmpty()) {
                closeWithTrace(TraceIds.newTraceId(), closeReasonName);
                return;
            }
            executable = claimedEntry.get();
        }

        String traceId = TraceIds.newTraceId();
        if (closeAfterExecute) {
            closeWithTrace(traceId, closeReasonName);
        }
        ActionDispatchResult result = ACTION_DISPATCHER.dispatch(executable, traceId);
        if (currentCallbacks != null) {
            currentCallbacks.onActionResult().accept(result);
        }
    }

    private void closeWithTrace(String traceId, String reason) {
        if (!active) {
            return;
        }
        focusMemory.remember(currentCategory(), interaction);
        active = false;
        categorySlideStartNanos = 0L;
        categorySlideStartOffsetPx = 0.0f;
        Callbacks previousCallbacks = callbacks;
        callbacks = null;
        if (previousCallbacks != null) {
            previousCallbacks.onClosed().run();
        }
        CfmLog.LOGGER.info(
            "event=menu.close trace_id={} module=menu class=CfmMenuOverlay method=closeWithTrace reason={} status=success",
            traceId,
            reason
        );
    }

    public void render(GuiGraphics guiGraphics, Minecraft minecraft) {
        if (!active
            || minecraft == null
            || minecraft.level == null
            || minecraft.screen != null
            || minecraft.options.hideGui) {
            return;
        }
        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();
        Font font = minecraft.font;
        if (layout == null || lastLayoutWidth != width || lastLayoutHeight != height) {
            layout = new MenuLayout(width, height, side);
            lastLayoutWidth = width;
            lastLayoutHeight = height;
        }

        boolean editModifierHeld = callbacks != null && callbacks.isEditModifierHeld().getAsBoolean();
        float slideOffsetX = currentSlideOffsetPx(System.nanoTime());
        CfmTheme.drawEdgeBackdrop(guiGraphics, width, height, side);

        boolean sliding = Math.abs(slideOffsetX) > 0.05f;
        if (sliding) {
            guiGraphics.pose().pushMatrix();
            guiGraphics.pose().translate(slideOffsetX, 0.0f);
        }

        renderPolygonalChain(guiGraphics, MenuInteraction.CENTER_ROW, !interaction.isFocusedAddSlot());

        for (int row = 0; row < MenuInteraction.VISIBLE_ENTRY_COUNT; row++) {
            MenuLayout.Bounds slotBounds = layout.boundsForVisibleRow(row);
            MenuInteraction.VisibleSlot slot = interaction.slotAtRow(row);
            boolean focused = row == MenuInteraction.CENTER_ROW;
            int distance = Math.abs(row - MenuInteraction.CENTER_ROW);

            switch (slot.kind()) {
                case EMPTY_FRAME -> renderEmptySlot(guiGraphics, slotBounds, row);
                case ADD_ACTION -> {
                    if (focused) {
                        renderFocusedAddCard(guiGraphics, font, width, height, slotBounds);
                    } else {
                        renderSecondaryAddSlot(guiGraphics, font, width, slotBounds, distance);
                    }
                }
                case ENTRY -> {
                    if (focused) {
                        renderFocusedCard(guiGraphics, font, width, height, slotBounds, slot.entry(), editModifierHeld);
                    } else {
                        renderSecondarySlot(guiGraphics, font, width, slotBounds, slot.entry(), distance);
                    }
                }
            }
        }

        renderScrollIndicators(guiGraphics, font, height);

        if (sliding) {
            guiGraphics.pose().popMatrix();
        }

        renderHeaderBar(guiGraphics, font, width);
        renderKeyHintBar(guiGraphics, font, width, height);
    }

    private void renderPolygonalChain(GuiGraphics guiGraphics, int activeSegment, boolean hasFocusedEntry) {
        List<MenuLayout.Point> vertices = layout.polygonalChainVertices();
        int segmentCount = Math.min(MenuLayout.POLYGONAL_SEGMENT_COUNT, vertices.size() - 1);

        for (int seg = 0; seg < segmentCount; seg++) {
            MenuLayout.Point a = vertices.get(seg);
            MenuLayout.Point b = vertices.get(seg + 1);
            boolean isActiveSeg = seg == activeSegment;
            int distance = Math.abs(seg - activeSegment);

            if (isActiveSeg) {
                int glowColor = hasFocusedEntry ? 0x3838BDF8 : 0x2638BDF8;
                int lineColor = hasFocusedEntry ? CfmTheme.ACCENT_CYAN : 0xCC38BDF8;
                CfmTheme.drawLineSegment(guiGraphics, a.x(), a.y(), b.x(), b.y(), 5.0f, glowColor);
                CfmTheme.drawLineSegment(guiGraphics, a.x(), a.y(), b.x(), b.y(), 2.5f, lineColor);
            } else {
                float fade = Math.max(0.42f, 1.0f - distance * 0.16f);
                int lineColor = CfmTheme.withAlpha(0xB894A3B8, fade);
                CfmTheme.drawLineSegment(guiGraphics, a.x(), a.y(), b.x(), b.y(), 1.5f, lineColor);
            }
        }

        for (int index = 0; index < vertices.size(); index++) {
            MenuLayout.Point vertex = vertices.get(index);
            boolean endpointOfActive = index == activeSegment || index == activeSegment + 1;
            int vx = Math.round(vertex.x());
            int vy = Math.round(vertex.y());
            if (endpointOfActive) {
                guiGraphics.fill(RenderPipelines.GUI, vx - 2, vy - 2, vx + 2, vy + 2, CfmTheme.ACCENT_CYAN);
            } else {
                int dist = Math.min(Math.abs(index - activeSegment), Math.abs(index - (activeSegment + 1)));
                float fade = Math.max(0.45f, 1.0f - dist * 0.16f);
                int dotColor = CfmTheme.withAlpha(0xD0CBD5E1, fade);
                guiGraphics.fill(RenderPipelines.GUI, vx - 1, vy - 1, vx + 2, vy + 2, dotColor);
            }
        }
    }

    private void renderEmptySlot(GuiGraphics guiGraphics, MenuLayout.Bounds bounds, int row) {
        int dist = Math.abs(row - MenuInteraction.CENTER_ROW);
        float fade = Math.max(0.32f, 0.85f - dist * 0.18f);
        int fill = CfmTheme.withAlpha(CfmTheme.SURFACE_EMPTY, fade);
        int border = CfmTheme.withAlpha(CfmTheme.BORDER_SUBTLE, fade);
        CfmTheme.drawPanel(guiGraphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), fill, border);
        int cx = bounds.x() + bounds.width() / 2;
        int cy = bounds.y() + bounds.height() / 2;
        guiGraphics.fill(RenderPipelines.GUI, cx - 1, cy - 1, cx + 1, cy + 1, CfmTheme.withAlpha(0x7094A3B8, fade));
    }

    private void renderFocusedAddCard(
        GuiGraphics guiGraphics,
        Font font,
        int width,
        int height,
        MenuLayout.Bounds slotBounds
    ) {
        String titleLabel = Component.translatable("cfm.menu.add_slot_title").getString();
        String tag = "NEW";

        int iconWellSize = 24;
        int badgeWidth = font.width(tag) + 8;
        int badgeHeight = font.lineHeight + 4;
        int contentWidth = font.width(titleLabel) + 10 + badgeWidth;
        int maxAvailableWidth = side == MenuLayout.Side.LEFT
            ? Math.max(slotBounds.width(), width - slotBounds.x() - 12)
            : Math.max(slotBounds.width(), slotBounds.x() + slotBounds.width() - 12);
        int desiredWidth = Math.max(FOCUSED_CARD_MIN_WIDTH, 7 + iconWellSize + 8 + contentWidth + 8);
        int cardWidth = Math.min(Math.min(FOCUSED_CARD_MAX_WIDTH, maxAvailableWidth), desiredWidth);
        int cardHeight = slotBounds.height() + 6;
        int cardY = Math.max(4, Math.min(slotBounds.y() - 3, height - cardHeight - 4));
        int cardX = side == MenuLayout.Side.LEFT
            ? slotBounds.x()
            : Math.max(4, slotBounds.x() + slotBounds.width() - cardWidth);

        CfmTheme.drawPanel(guiGraphics, cardX, cardY, cardWidth, cardHeight, CfmTheme.SURFACE_FOCUSED, CfmTheme.BORDER_FOCUSED);
        int accentX = side == MenuLayout.Side.LEFT ? cardX : cardX + cardWidth - 2;
        guiGraphics.fill(RenderPipelines.GUI, accentX, cardY + 1, accentX + 2, cardY + cardHeight - 1, CfmTheme.ACCENT_CYAN);

        int iconWellX = side == MenuLayout.Side.LEFT
            ? cardX + 7
            : cardX + cardWidth - 7 - iconWellSize;
        int iconWellY = cardY + (cardHeight - iconWellSize) / 2;
        CfmTheme.drawPanel(guiGraphics, iconWellX, iconWellY, iconWellSize, iconWellSize, CfmTheme.ICON_WELL_BG, CfmTheme.ACCENT_CYAN_DIM);
        int plusX = iconWellX + (iconWellSize - font.width("+")) / 2;
        int plusY = iconWellY + (iconWellSize - font.lineHeight) / 2;
        guiGraphics.drawString(font, "+", plusX, plusY, CfmTheme.ACCENT_CYAN, true);

        int textAreaWidth = Math.max(0, cardWidth - iconWellSize - 22);
        if (textAreaWidth >= 32) {
            int badgeY = cardY + (cardHeight - badgeHeight) / 2;
            int titleY = cardY + (cardHeight - font.lineHeight) / 2;

            if (side == MenuLayout.Side.LEFT) {
                int textX = iconWellX + iconWellSize + 8;
                int badgeX = cardX + cardWidth - badgeWidth - 5;
                int labelMaxWidth = Math.max(16, badgeX - textX - 6);
                String clippedTitle = font.plainSubstrByWidth(titleLabel, labelMaxWidth);
                guiGraphics.drawString(font, clippedTitle, textX, titleY, CfmTheme.TEXT_PRIMARY, true);
                if (badgeX >= textX) {
                    CfmTheme.drawBadge(guiGraphics, font, tag, badgeX, badgeY, 0xCC0A121C, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
                }
            } else {
                int textRight = iconWellX - 8;
                int badgeX = cardX + 5;
                int labelMaxWidth = Math.max(16, textRight - (badgeX + badgeWidth + 6));
                String clippedTitle = font.plainSubstrByWidth(titleLabel, labelMaxWidth);
                if (badgeX + badgeWidth <= textRight) {
                    CfmTheme.drawBadge(guiGraphics, font, tag, badgeX, badgeY, 0xCC0A121C, CfmTheme.ACCENT_CYAN_DIM, CfmTheme.ACCENT_CYAN);
                }
                int titleX = textRight - font.width(clippedTitle);
                guiGraphics.drawString(font, clippedTitle, titleX, titleY, CfmTheme.TEXT_PRIMARY, true);
            }
        }
    }

    private void renderSecondaryAddSlot(
        GuiGraphics guiGraphics,
        Font font,
        int width,
        MenuLayout.Bounds bounds,
        int distance
    ) {
        float fade = switch (distance) {
            case 1 -> 0.88f;
            case 2 -> 0.72f;
            default -> 0.56f;
        };
        int tileFill = CfmTheme.withAlpha(0xCC0E1A2A, fade);
        int tileBorder = CfmTheme.withAlpha(CfmTheme.ACCENT_CYAN_DIM, fade);
        CfmTheme.drawPanel(guiGraphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), tileFill, tileBorder);

        int plusX = bounds.x() + (bounds.width() - font.width("+")) / 2;
        int plusY = bounds.y() + (bounds.height() - font.lineHeight) / 2;
        guiGraphics.drawString(font, "+", plusX, plusY, CfmTheme.withAlpha(CfmTheme.ACCENT_CYAN, fade), true);

        int maxWidth = side == MenuLayout.Side.LEFT
            ? Math.max(0, Math.min(144, width - (bounds.x() + bounds.width() + 18)))
            : Math.max(0, Math.min(144, bounds.x() - 18));
        if (maxWidth < 20) {
            return;
        }
        String labelText = Component.translatable("cfm.menu.add_slot_title").getString();
        String clipped = font.plainSubstrByWidth(labelText, maxWidth);
        int pillWidth = font.width(clipped) + 12;
        int pillHeight = 18;
        int pillY = bounds.y() + (bounds.height() - pillHeight) / 2;
        int pillX = side == MenuLayout.Side.LEFT
            ? bounds.x() + bounds.width() + 8
            : bounds.x() - pillWidth - 8;

        guiGraphics.fill(RenderPipelines.GUI, pillX, pillY, pillX + pillWidth, pillY + pillHeight, CfmTheme.withAlpha(0xC40B111B, fade));
        CfmTheme.drawBorder(guiGraphics, pillX, pillY, pillWidth, pillHeight, CfmTheme.withAlpha(CfmTheme.ACCENT_CYAN_DIM, fade * 0.8f));
        guiGraphics.drawString(font, clipped, pillX + 6, pillY + 5, CfmTheme.withAlpha(CfmTheme.ACCENT_CYAN, Math.min(1.0f, fade + 0.08f)), true);
    }

    private void renderFocusedCard(
        GuiGraphics guiGraphics,
        Font font,
        int width,
        int height,
        MenuLayout.Bounds slotBounds,
        MenuEntry entry,
        boolean editModifierHeld
    ) {
        boolean available = entry.isAvailable();
        String tag = editModifierHeld ? "EDIT" : CfmTheme.actionTypeTag(entry.actionType());
        int accent = editModifierHeld
            ? CfmTheme.ACCENT_AMBER
            : (!available
                ? CfmTheme.ACCENT_RED
                : (entry.isCategory() ? CfmTheme.ACCENT_AMBER : CfmTheme.actionTypeAccent(entry.actionType())));

        String rawTitle = entry.isCategory() ? entry.label() + " ›" : entry.label();
        String rawSubtitle = buildFocusedSubtitle(entry, editModifierHeld);
        boolean hasSubtitle = !rawSubtitle.isEmpty();
        int iconWellSize = 24;
        int badgeWidth = font.width(tag) + 8;
        int badgeHeight = font.lineHeight + 4;
        int contentWidth = Math.max(font.width(rawTitle) + 10 + badgeWidth, hasSubtitle ? font.width(rawSubtitle) : 0);

        int maxAvailableWidth = side == MenuLayout.Side.LEFT
            ? Math.max(slotBounds.width(), width - slotBounds.x() - 12)
            : Math.max(slotBounds.width(), slotBounds.x() + slotBounds.width() - 12);
        int desiredWidth = Math.max(FOCUSED_CARD_MIN_WIDTH, 7 + iconWellSize + 8 + contentWidth + 8);
        int cardWidth = Math.min(Math.min(FOCUSED_CARD_MAX_WIDTH, maxAvailableWidth), desiredWidth);
        int cardHeight = slotBounds.height() + (hasSubtitle ? 8 : 6);
        int cardY = Math.max(4, Math.min(slotBounds.y() - (hasSubtitle ? 4 : 3), height - cardHeight - 4));
        int cardX = side == MenuLayout.Side.LEFT
            ? slotBounds.x()
            : Math.max(4, slotBounds.x() + slotBounds.width() - cardWidth);

        int fillColor = !available && !editModifierHeld
            ? CfmTheme.SURFACE_DISABLED
            : CfmTheme.SURFACE_FOCUSED;
        int borderColor = editModifierHeld
            ? CfmTheme.ACCENT_AMBER
            : (!available ? CfmTheme.BORDER_DISABLED : CfmTheme.BORDER_FOCUSED);

        CfmTheme.drawPanel(guiGraphics, cardX, cardY, cardWidth, cardHeight, fillColor, borderColor);

        int accentX = side == MenuLayout.Side.LEFT ? cardX : cardX + cardWidth - 2;
        guiGraphics.fill(RenderPipelines.GUI, accentX, cardY + 1, accentX + 2, cardY + cardHeight - 1, accent);

        int iconWellX = side == MenuLayout.Side.LEFT
            ? cardX + 7
            : cardX + cardWidth - 7 - iconWellSize;
        int iconWellY = cardY + (cardHeight - iconWellSize) / 2;
        CfmTheme.drawPanel(guiGraphics, iconWellX, iconWellY, iconWellSize, iconWellSize, CfmTheme.ICON_WELL_BG, CfmTheme.BORDER_SUBTLE);
        renderEntryIconCentered(guiGraphics, font, entry, iconWellX, iconWellY, iconWellSize, iconWellSize);

        int textAreaWidth = Math.max(0, cardWidth - iconWellSize - 22);
        if (textAreaWidth >= 32) {
            int badgeY = hasSubtitle ? cardY + 5 : cardY + (cardHeight - badgeHeight) / 2;
            int titleY = hasSubtitle ? cardY + 8 : cardY + (cardHeight - font.lineHeight) / 2;
            int subtitleY = cardY + 23;
            int titleColor = available || editModifierHeld ? CfmTheme.TEXT_PRIMARY : CfmTheme.TEXT_ERROR;

            if (side == MenuLayout.Side.LEFT) {
                int textX = iconWellX + iconWellSize + 8;
                int badgeX = cardX + cardWidth - badgeWidth - 5;
                int labelMaxWidth = Math.max(16, badgeX - textX - 6);
                String titleText = font.plainSubstrByWidth(rawTitle, labelMaxWidth);
                guiGraphics.drawString(font, titleText, textX, titleY, titleColor, true);
                if (badgeX >= textX) {
                    CfmTheme.drawBadge(guiGraphics, font, tag, badgeX, badgeY, 0xCC0A121C, CfmTheme.withAlpha(accent, 0.65f), accent);
                }
                if (hasSubtitle) {
                    int subMaxWidth = Math.max(16, cardX + cardWidth - 6 - textX);
                    String subtitleText = font.plainSubstrByWidth(rawSubtitle, subMaxWidth);
                    guiGraphics.drawString(font, subtitleText, textX, subtitleY, CfmTheme.TEXT_ERROR, false);
                }
            } else {
                int textRight = iconWellX - 8;
                int badgeX = cardX + 5;
                int labelMaxWidth = Math.max(16, textRight - (badgeX + badgeWidth + 6));
                String titleText = font.plainSubstrByWidth(rawTitle, labelMaxWidth);
                if (badgeX + badgeWidth <= textRight) {
                    CfmTheme.drawBadge(guiGraphics, font, tag, badgeX, badgeY, 0xCC0A121C, CfmTheme.withAlpha(accent, 0.65f), accent);
                }
                int titleX = textRight - font.width(titleText);
                guiGraphics.drawString(font, titleText, titleX, titleY, titleColor, true);
                if (hasSubtitle) {
                    int subMaxWidth = Math.max(16, textRight - (cardX + 6));
                    String subtitleText = font.plainSubstrByWidth(rawSubtitle, subMaxWidth);
                    int subX = textRight - font.width(subtitleText);
                    guiGraphics.drawString(font, subtitleText, subX, subtitleY, CfmTheme.TEXT_ERROR, false);
                }
            }
        }
    }

    private String buildFocusedSubtitle(MenuEntry entry, boolean editModifierHeld) {
        if (!entry.isAvailable() && !editModifierHeld) {
            String reason = entry.availability().reasonMessage();
            return reason.isBlank() ? entry.availability().reasonCode() : reason;
        }
        return "";
    }

    private void renderSecondarySlot(
        GuiGraphics guiGraphics,
        Font font,
        int width,
        MenuLayout.Bounds bounds,
        MenuEntry entry,
        int distance
    ) {
        float fade = switch (distance) {
            case 1 -> 0.92f;
            case 2 -> 0.76f;
            default -> 0.60f;
        };
        boolean available = entry.isAvailable();
        int tileFill = CfmTheme.withAlpha(available ? CfmTheme.SURFACE_BG : CfmTheme.SURFACE_DISABLED, fade);
        int tileBorder = CfmTheme.withAlpha(available ? CfmTheme.BORDER_SUBTLE : CfmTheme.BORDER_DISABLED, fade);
        CfmTheme.drawPanel(guiGraphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), tileFill, tileBorder);
        renderEntryIconCentered(guiGraphics, font, entry, bounds.x(), bounds.y(), bounds.width(), bounds.height());

        String labelText = entry.isCategory() ? entry.label() + " ›" : entry.label();
        if (!available) {
            labelText = labelText + " [!]";
        }
        int maxWidth = side == MenuLayout.Side.LEFT
            ? Math.max(0, Math.min(144, width - (bounds.x() + bounds.width() + 18)))
            : Math.max(0, Math.min(144, bounds.x() - 18));
        if (maxWidth < 20) {
            return;
        }

        String clipped = font.plainSubstrByWidth(labelText, maxWidth);
        int pillWidth = font.width(clipped) + 12;
        int pillHeight = 18;
        int pillY = bounds.y() + (bounds.height() - pillHeight) / 2;
        int pillX = side == MenuLayout.Side.LEFT
            ? bounds.x() + bounds.width() + 8
            : bounds.x() - pillWidth - 8;

        guiGraphics.fill(RenderPipelines.GUI, pillX, pillY, pillX + pillWidth, pillY + pillHeight, CfmTheme.withAlpha(0xC40B111B, fade));
        CfmTheme.drawBorder(guiGraphics, pillX, pillY, pillWidth, pillHeight, CfmTheme.withAlpha(CfmTheme.BORDER_SUBTLE, fade * 0.75f));
        int textColor = CfmTheme.withAlpha(available ? CfmTheme.TEXT_PRIMARY : CfmTheme.TEXT_ERROR, Math.min(1.0f, fade + 0.08f));
        guiGraphics.drawString(font, clipped, pillX + 6, pillY + 5, textColor, true);
    }

    private void renderScrollIndicators(GuiGraphics guiGraphics, Font font, int height) {
        if (interaction.totalSlotCount() <= MenuInteraction.VISIBLE_ENTRY_COUNT) {
            return;
        }
        MenuLayout.Bounds topSlot = layout.boundsForVisibleRow(0);
        MenuLayout.Bounds bottomSlot = layout.boundsForVisibleRow(MenuInteraction.VISIBLE_ENTRY_COUNT - 1);
        if (topSlot.y() >= 14) {
            String up = "▲";
            int x = topSlot.x() + (topSlot.width() - font.width(up)) / 2;
            guiGraphics.drawString(font, up, x, topSlot.y() - 11, CfmTheme.ACCENT_CYAN, true);
        }
        if (bottomSlot.y() + bottomSlot.height() + 12 <= height) {
            String down = "▼";
            int x = bottomSlot.x() + (bottomSlot.width() - font.width(down)) / 2;
            guiGraphics.drawString(font, down, x, bottomSlot.y() + bottomSlot.height() + 3, CfmTheme.ACCENT_CYAN, true);
        }
    }

    private void renderHeaderBar(GuiGraphics guiGraphics, Font font, int width) {
        String modeLabel = Component.translatable(
            activationMode == MenuActivationState.Mode.HOLD ? "cfm.menu.mode_hold" : "cfm.menu.mode_toggle"
        ).getString();
        String counter = interaction.isFocusedAddSlot()
            ? "+ New"
            : (interaction.focusedIndex() + 1) + "/" + interaction.entryCount();
        String breadcrumb = buildBreadcrumb();
        String metaLine = (profileBadge.isBlank() ? "" : profileBadge + " · ") + breadcrumb + " · " + counter;

        int modeColor = activationMode == MenuActivationState.Mode.HOLD ? CfmTheme.ACCENT_AMBER : CfmTheme.ACCENT_GREEN;
        int fixedPrefixW = 10 + font.width("CFM") + 8 + font.width(modeLabel) + 14;
        int maxBarW = Math.max(130, Math.min(340, width - 24));
        String clippedMeta = font.plainSubstrByWidth(metaLine, Math.max(24, maxBarW - fixedPrefixW - 10));
        int barWidth = Math.min(maxBarW, fixedPrefixW + font.width(clippedMeta) + 10);
        int barHeight = 22;
        int barY = 10;
        int barX = side == MenuLayout.Side.LEFT ? 12 : Math.max(12, width - barWidth - 12);

        CfmTheme.drawPanel(guiGraphics, barX, barY, barWidth, barHeight, CfmTheme.PANEL_HEADER_BG, CfmTheme.BORDER_SUBTLE);
        int accentX = side == MenuLayout.Side.LEFT ? barX : barX + barWidth - 2;
        guiGraphics.fill(RenderPipelines.GUI, accentX, barY + 1, accentX + 2, barY + barHeight - 1, CfmTheme.ACCENT_CYAN);

        int cursorX = barX + 8;
        guiGraphics.drawString(font, "CFM", cursorX, barY + 7, CfmTheme.ACCENT_CYAN, true);
        cursorX += font.width("CFM") + 6;
        guiGraphics.drawString(font, modeLabel, cursorX, barY + 7, modeColor, false);
        cursorX += font.width(modeLabel) + 6;
        guiGraphics.fill(RenderPipelines.GUI, cursorX, barY + 5, cursorX + 1, barY + barHeight - 5, CfmTheme.BORDER_SUBTLE);
        cursorX += 6;
        guiGraphics.drawString(font, clippedMeta, cursorX, barY + 7, CfmTheme.TEXT_SECONDARY, false);
    }

    private void renderKeyHintBar(GuiGraphics guiGraphics, Font font, int width, int height) {
        String editKeyName = callbacks != null && callbacks.editModifierName() != null
            ? callbacks.editModifierName().get()
            : "";
        String rawHelp;
        if (editKeyName == null || editKeyName.isBlank()) {
            String helpKey = categoryStack.size() > 1
                ? "cfm.menu.help_hud_subcategory_no_edit"
                : "cfm.menu.help_hud_no_edit";
            rawHelp = Component.translatable(helpKey).getString();
        } else {
            String helpKey = categoryStack.size() > 1
                ? "cfm.menu.help_hud_subcategory"
                : "cfm.menu.help_hud";
            rawHelp = Component.translatable(helpKey, editKeyName).getString();
        }
        String helpText = font.plainSubstrByWidth(rawHelp, Math.max(40, width - 28));
        int barWidth = font.width(helpText) + 18;
        int barHeight = 18;
        int barX = Math.max(4, (width - barWidth) / 2);
        int bottomOffset = height > 180 ? 44 : 10;
        int barY = Math.max(4, height - barHeight - bottomOffset);

        CfmTheme.drawPanel(guiGraphics, barX, barY, barWidth, barHeight, 0xCC0B111B, CfmTheme.BORDER_SUBTLE);
        guiGraphics.drawString(font, helpText, barX + 9, barY + 5, CfmTheme.TEXT_SECONDARY, false);
    }

    private void renderEntryIconCentered(GuiGraphics guiGraphics, Font font, MenuEntry entry, int x, int y, int w, int h) {
        ItemStack iconStack = ItemStackSnapshot.resolveDisplayStack(entry.iconId(), entry.iconData());
        if (!iconStack.isEmpty()) {
            guiGraphics.renderFakeItem(iconStack, x + (w - 16) / 2, y + (h - 16) / 2);
            return;
        }
        String glyph = entry.isCategory() ? "+" : (!entry.isAvailable() ? "!" : entry.label().substring(0, 1).toUpperCase());
        int glyphX = x + (w - font.width(glyph)) / 2;
        int glyphY = y + (h - font.lineHeight) / 2;
        int glyphColor = !entry.isAvailable()
            ? CfmTheme.ACCENT_RED
            : (entry.isCategory() ? CfmTheme.ACCENT_AMBER : CfmTheme.actionTypeAccent(entry.actionType()));
        guiGraphics.drawString(font, glyph, glyphX, glyphY, glyphColor, true);
    }

    private String buildBreadcrumb() {
        List<String> parts = categoryStack.stream().toList().reversed();
        return String.join(" › ", parts);
    }
}
