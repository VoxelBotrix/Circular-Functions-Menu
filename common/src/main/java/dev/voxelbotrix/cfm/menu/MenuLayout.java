package dev.voxelbotrix.cfm.menu;

import java.util.List;

public final class MenuLayout {
    public static final int SLOT_SIZE = 30;
    public static final int POLYGONAL_SEGMENT_COUNT = MenuInteraction.VISIBLE_ENTRY_COUNT;
    public static final double SEGMENT_ANGLE_DEGREES = 10.0;
    public static final double TOTAL_ARC_DEGREES = POLYGONAL_SEGMENT_COUNT * SEGMENT_ANGLE_DEGREES;

    private static final double SEGMENT_ANGLE_RAD = Math.toRadians(SEGMENT_ANGLE_DEGREES);
    private static final double HALF_ARC_RAD = Math.toRadians(TOTAL_ARC_DEGREES * 0.5);
    private static final double OUTER_SLOT_ANGLE_RAD = Math.toRadians(((POLYGONAL_SEGMENT_COUNT - 1) * 0.5) * SEGMENT_ANGLE_DEGREES);
    private static final float CHAIN_EDGE_X = 18.0f;
    private static final float MAX_CHAIN_RADIUS = 208.0f;
    private static final float SLOT_RADIAL_OFFSET = 36.0f;

    private final int width;
    private final int height;
    private final Side side;
    private final float chainRadius;
    private final float slotRadius;
    private final float circleCenterXFromLeft;
    private final float circleCenterY;
    private final List<Point> chainVertices;
    private final Bounds[] rowBounds = new Bounds[MenuInteraction.VISIBLE_ENTRY_COUNT];

    public MenuLayout(int width, int height, Side side) {
        this.width = width;
        this.height = height;
        this.side = side;
        this.circleCenterY = height * 0.5f;

        float verticalMargin = height >= 260 ? 40.0f : 4.0f;
        float halfAvailableY = Math.max(0.0f, circleCenterY - verticalMargin);
        float maxRadiusFromChainHeight = (float) (halfAvailableY / Math.sin(HALF_ARC_RAD));
        float maxRadiusFromSlotHeight = (float) (Math.max(0.0f, halfAvailableY - SLOT_SIZE * 0.5f) / Math.sin(OUTER_SLOT_ANGLE_RAD)
            - SLOT_RADIAL_OFFSET) / (float) Math.cos(SEGMENT_ANGLE_RAD * 0.5);
        this.chainRadius = Math.max(0.0f, Math.min(MAX_CHAIN_RADIUS, Math.min(maxRadiusFromChainHeight, maxRadiusFromSlotHeight)));

        float midSegmentRadius = (float) (chainRadius * Math.cos(SEGMENT_ANGLE_RAD * 0.5));
        float radialGap = height >= 200 && width >= 200 ? SLOT_RADIAL_OFFSET : Math.min(SLOT_RADIAL_OFFSET, width * 0.15f);
        this.slotRadius = midSegmentRadius + radialGap;
        this.circleCenterXFromLeft = CHAIN_EDGE_X - (float) (chainRadius * Math.cos(HALF_ARC_RAD));

        this.chainVertices = calculatePolygonalChain();
        for (int row = 0; row < rowBounds.length; row++) {
            rowBounds[row] = calculateBounds(row);
        }
    }

    public Bounds boundsForVisibleRow(int row) {
        if (row < 0 || row >= MenuInteraction.VISIBLE_ENTRY_COUNT) {
            throw new IndexOutOfBoundsException("Visible row must be in [0, 6]");
        }
        return rowBounds[row];
    }

    public List<Point> polygonalChainVertices() {
        return chainVertices;
    }

    private List<Point> calculatePolygonalChain() {
        Point[] vertices = new Point[POLYGONAL_SEGMENT_COUNT + 1];
        double halfSegments = POLYGONAL_SEGMENT_COUNT * 0.5;
        float minX = Math.min(4.0f, width * 0.5f);
        float maxX = Math.max(minX, width - 4.0f);
        float minY = Math.min(4.0f, height * 0.5f);
        float maxY = Math.max(minY, height - 4.0f);

        for (int index = 0; index <= POLYGONAL_SEGMENT_COUNT; index++) {
            double theta = (index - halfSegments) * SEGMENT_ANGLE_RAD;
            float rawXFromLeft = circleCenterXFromLeft + (float) (chainRadius * Math.cos(theta));
            float rawY = circleCenterY + (float) (chainRadius * Math.sin(theta));
            float xFromLeft = Math.max(minX, Math.min(maxX, rawXFromLeft));
            float x = side == Side.LEFT ? xFromLeft : width - xFromLeft;
            float y = Math.max(minY, Math.min(maxY, rawY));
            vertices[index] = new Point(x, y);
        }
        return List.of(vertices);
    }

    private Bounds calculateBounds(int row) {
        int relativeRow = row - MenuInteraction.VISIBLE_ENTRY_COUNT / 2;
        double theta = relativeRow * SEGMENT_ANGLE_RAD;
        float centerXFromLeft = circleCenterXFromLeft + (float) (slotRadius * Math.cos(theta));
        float centerY = circleCenterY + (float) (slotRadius * Math.sin(theta));

        int maxX = Math.max(0, width - SLOT_SIZE);
        int maxY = Math.max(0, height - SLOT_SIZE);
        int xFromLeft = Math.max(0, Math.min(Math.round(centerXFromLeft - SLOT_SIZE * 0.5f), maxX));
        int x = side == Side.LEFT ? xFromLeft : maxX - xFromLeft;
        int y = Math.max(0, Math.min(Math.round(centerY - SLOT_SIZE * 0.5f), maxY));
        return new Bounds(x, y, SLOT_SIZE, SLOT_SIZE);
    }

    public enum Side {
        LEFT,
        CENTER,
        RIGHT;

        public Side next() {
            return switch (this) {
                case LEFT -> CENTER;
                case CENTER -> RIGHT;
                case RIGHT -> LEFT;
            };
        }

        public Side opposite() {
            return this == LEFT ? RIGHT : LEFT;
        }
    }

    public record Bounds(int x, int y, int width, int height) {
        public boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    public record Point(float x, float y) {
    }
}
