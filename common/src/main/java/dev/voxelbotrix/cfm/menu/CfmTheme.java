package dev.voxelbotrix.cfm.menu;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;

public final class CfmTheme {
    public static final int BACKDROP_DIM = 0x8A080C12;
    public static final int PANEL_BG = 0xEB0D141E;
    public static final int PANEL_HEADER_BG = 0xEE111A27;
    public static final int PANEL_INNER_BG = 0xC80A1018;
    public static final int SURFACE_BG = 0xDC101824;
    public static final int SURFACE_HOVER = 0xEC19283B;
    public static final int SURFACE_FOCUSED = 0xF0111D2D;
    public static final int SURFACE_FOCUSED_HOVER = 0xF516283D;
    public static final int SURFACE_EMPTY = 0x8C0C131D;
    public static final int SURFACE_DISABLED = 0xDC241218;
    public static final int ICON_WELL_BG = 0xCC090F17;

    public static final int ACCENT_CYAN = 0xFF38BDF8;
    public static final int ACCENT_CYAN_DIM = 0x9938BDF8;
    public static final int ACCENT_AMBER = 0xFFFBBF24;
    public static final int ACCENT_GREEN = 0xFF4ADE80;
    public static final int ACCENT_PURPLE = 0xFFC084FC;
    public static final int ACCENT_RED = 0xFFF87171;

    public static final int BORDER_SUBTLE = 0x4594A3B8;
    public static final int BORDER_STRONG = 0x70CBD5E1;
    public static final int BORDER_FOCUSED = 0xEE38BDF8;
    public static final int BORDER_DISABLED = 0xCCF87171;
    public static final int HIGHLIGHT_TOP = 0x16FFFFFF;

    public static final int TEXT_PRIMARY = 0xFFF8FAFC;
    public static final int TEXT_SECONDARY = 0xFFCBD5E1;
    public static final int TEXT_MUTED = 0xFF8FA3B8;
    public static final int TEXT_WARN = 0xFFFDE68A;
    public static final int TEXT_ERROR = 0xFFFCA5A5;
    public static final int TEXT_SUCCESS = 0xFF86EFAC;

    static final int MARQUEE_GAP_PX = 24;
    private static final double MARQUEE_SPEED_PX_PER_SEC = 32.0;
    private static final double MARQUEE_PAUSE_SECONDS = 0.75;

    private CfmTheme() {
    }

    public static void drawPanel(GuiGraphics guiGraphics, int x, int y, int width, int height, int fillColor, int borderColor) {
        if (width <= 0 || height <= 0) {
            return;
        }
        guiGraphics.fill(RenderPipelines.GUI, x, y, x + width, y + height, fillColor);
        drawBorder(guiGraphics, x, y, width, height, borderColor);
        if (width > 2 && height > 2) {
            guiGraphics.fill(RenderPipelines.GUI, x + 1, y + 1, x + width - 1, y + 2, HIGHLIGHT_TOP);
        }
    }

    public static void drawBorder(GuiGraphics guiGraphics, int x, int y, int width, int height, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }
        guiGraphics.fill(RenderPipelines.GUI, x, y, x + width, y + 1, color);
        guiGraphics.fill(RenderPipelines.GUI, x, y + height - 1, x + width, y + height, color);
        guiGraphics.fill(RenderPipelines.GUI, x, y + 1, x + 1, y + height - 1, color);
        guiGraphics.fill(RenderPipelines.GUI, x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    public static int drawBadge(
        GuiGraphics guiGraphics,
        Font font,
        String text,
        int x,
        int y,
        int bgColor,
        int borderColor,
        int textColor
    ) {
        int textWidth = font.width(text);
        int badgeWidth = textWidth + 8;
        int badgeHeight = font.lineHeight + 4;
        guiGraphics.fill(RenderPipelines.GUI, x, y, x + badgeWidth, y + badgeHeight, bgColor);
        drawBorder(guiGraphics, x, y, badgeWidth, badgeHeight, borderColor);
        guiGraphics.drawString(font, text, x + 4, y + 2, textColor, false);
        return badgeWidth;
    }

    public static int computeMarqueeOffsetPx(int textWidth, int maxWidth, long nowNanos) {
        if (textWidth <= maxWidth || maxWidth <= 0) {
            return 0;
        }
        int cyclePx = textWidth + MARQUEE_GAP_PX;
        double scrollSec = cyclePx / MARQUEE_SPEED_PX_PER_SEC;
        double periodSec = MARQUEE_PAUSE_SECONDS + scrollSec;
        double seconds = (nowNanos & Long.MAX_VALUE) / 1_000_000_000.0;
        double phase = seconds % periodSec;
        if (phase <= MARQUEE_PAUSE_SECONDS) {
            return 0;
        }
        int offset = (int) Math.floor((phase - MARQUEE_PAUSE_SECONDS) * MARQUEE_SPEED_PX_PER_SEC);
        return Math.min(cyclePx, Math.max(0, offset));
    }

    public static void drawMarqueeText(
        GuiGraphics guiGraphics,
        Font font,
        String text,
        int x,
        int y,
        int maxWidth,
        int color,
        boolean shadow
    ) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return;
        }
        int textWidth = font.width(text);
        if (textWidth <= maxWidth) {
            guiGraphics.drawString(font, text, x, y, color, shadow);
            return;
        }
        int offset = computeMarqueeOffsetPx(textWidth, maxWidth, System.nanoTime());
        int cyclePx = textWidth + MARQUEE_GAP_PX;
        guiGraphics.enableScissor(x, y - 1, x + maxWidth, y + font.lineHeight + 2);
        guiGraphics.drawString(font, text, x - offset, y, color, shadow);
        guiGraphics.drawString(font, text, x - offset + cyclePx, y, color, shadow);
        guiGraphics.disableScissor();
    }

    public static void drawEdgeBackdrop(GuiGraphics guiGraphics, int screenWidth, int screenHeight, MenuLayout.Side side) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            return;
        }
        int span = Math.max(120, Math.min(250, Math.round(screenWidth * 0.30f)));
        int mid = Math.max(1, Math.round(span * 0.45f));
        int colorEdge = 0x7A070B12;
        int colorMid = 0x2E070B12;
        int colorClear = 0x00070B12;

        guiGraphics.pose().pushMatrix();
        if (side == MenuLayout.Side.LEFT) {
            guiGraphics.pose().translate(0.0f, (float) screenHeight);
            guiGraphics.pose().rotate((float) (-Math.PI / 2.0));
        } else {
            guiGraphics.pose().translate((float) screenWidth, 0.0f);
            guiGraphics.pose().rotate((float) (Math.PI / 2.0));
        }
        guiGraphics.fillGradient(0, 0, screenHeight, mid, colorEdge, colorMid);
        guiGraphics.fillGradient(0, mid, screenHeight, span, colorMid, colorClear);
        guiGraphics.pose().popMatrix();
    }

    public static void drawLineSegment(
        GuiGraphics guiGraphics,
        float x1,
        float y1,
        float x2,
        float y2,
        float thickness,
        int color
    ) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.hypot(dx, dy);
        if (length < 0.5f || thickness <= 0.0f) {
            return;
        }
        float angle = (float) Math.atan2(dy, dx);
        int lineThickness = Math.max(1, Math.round(thickness));
        int lineLength = Math.max(1, Math.round(length));

        guiGraphics.pose().pushMatrix();
        guiGraphics.pose().translate(x1, y1);
        guiGraphics.pose().rotate(angle);
        guiGraphics.pose().translate(0.0f, -lineThickness * 0.5f);
        guiGraphics.fill(RenderPipelines.GUI, 0, 0, lineLength, lineThickness, color);
        guiGraphics.pose().popMatrix();
    }

    public static void drawScrollbar(
        GuiGraphics guiGraphics,
        int x,
        int top,
        int bottom,
        int totalItems,
        int visibleItems,
        int scrollOffset
    ) {
        int trackHeight = bottom - top;
        if (trackHeight <= 4 || totalItems <= visibleItems) {
            return;
        }
        guiGraphics.fill(RenderPipelines.GUI, x, top, x + 3, bottom, 0x401E293B);
        int thumbHeight = Math.max(18, (int) ((long) trackHeight * visibleItems / totalItems));
        int maxOffset = Math.max(1, totalItems - visibleItems);
        int thumbTop = top + (int) ((long) (trackHeight - thumbHeight) * scrollOffset / maxOffset);
        guiGraphics.fill(RenderPipelines.GUI, x, thumbTop, x + 3, thumbTop + thumbHeight, ACCENT_CYAN_DIM);
    }

    public static int withAlpha(int argb, float multiplier) {
        int alpha = (argb >>> 24) & 0xFF;
        int scaled = Math.max(0, Math.min(255, Math.round(alpha * multiplier)));
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    public static String actionTypeTag(String actionType) {
        if (actionType == null || actionType.isBlank()) {
            return "ACT";
        }
        return switch (actionType) {
            case BuiltinActionIds.ITEM_USE -> "ITEM";
            case BuiltinActionIds.KEYBIND -> "KEY";
            case BuiltinActionIds.COMMAND -> "CMD";
            case BuiltinActionIds.CATEGORY -> "CAT";
            default -> "EXT";
        };
    }

    public static int actionTypeAccent(String actionType) {
        if (actionType == null) {
            return ACCENT_CYAN;
        }
        return switch (actionType) {
            case BuiltinActionIds.ITEM_USE -> ACCENT_GREEN;
            case BuiltinActionIds.KEYBIND -> ACCENT_CYAN;
            case BuiltinActionIds.COMMAND -> ACCENT_AMBER;
            case BuiltinActionIds.CATEGORY -> ACCENT_AMBER;
            default -> TEXT_SECONDARY;
        };
    }
}
