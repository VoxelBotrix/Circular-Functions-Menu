package dev.voxelbotrix.cfm.menu;

import java.util.ArrayList;
import java.util.List;

public final class RadialMenuLayout {
    public static final int MIN_SIDES = 6;
    public static final int MAX_SIDES = 12;

    private static final float DEFAULT_INNER_RADIUS = 72.0f;
    private static final float DEFAULT_OUTER_RADIUS = 122.0f;
    private static final float HOVER_INNER_DELTA = -2.0f;
    private static final float HOVER_OUTER_DELTA = 5.0f;

    private final int width;
    private final int height;
    private final float centerX;
    private final float centerY;
    private final float innerRadius;
    private final float outerRadius;
    private final float deadzoneRadius;
    private final int sideCount;
    private final int bottomSectorIndex;
    private final boolean hasAddSlot;
    private final List<Sector> sectors;

    public RadialMenuLayout(int width, int height, int entryCount) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.centerX = this.width * 0.5f;
        this.centerY = this.height * 0.5f;

        float maxOuter = Math.max(24.0f, Math.min(this.width, this.height) * 0.5f - 26.0f);
        float scale = Math.min(1.0f, maxOuter / DEFAULT_OUTER_RADIUS);
        this.outerRadius = DEFAULT_OUTER_RADIUS * scale;
        this.innerRadius = DEFAULT_INNER_RADIUS * scale;
        this.deadzoneRadius = Math.max(12.0f, this.innerRadius * 0.50f);

        int safeEntries = Math.max(0, entryCount);
        this.sideCount = computeSideCount(safeEntries);
        this.bottomSectorIndex = this.sideCount / 2;
        this.hasAddSlot = safeEntries < MAX_SIDES;
        this.sectors = buildSectors(safeEntries);
    }

    public static int computeSideCount(int entryCount) {
        int safeEntries = Math.max(0, entryCount);
        return Math.max(MIN_SIDES, Math.min(MAX_SIDES, safeEntries + 1));
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public float centerX() {
        return centerX;
    }

    public float centerY() {
        return centerY;
    }

    public float innerRadius() {
        return innerRadius;
    }

    public float outerRadius() {
        return outerRadius;
    }

    public float innerApothem() {
        return innerRadius * (float) Math.cos(Math.PI / sideCount);
    }

    public float maxInscribedBoxWidth(float boxHeight, float margin) {
        float effectiveRadius = Math.max(0.0f, innerApothem() - Math.max(0.0f, margin));
        float halfHeight = Math.max(0.0f, boxHeight * 0.5f);
        if (effectiveRadius <= halfHeight) {
            return 0.0f;
        }
        return (float) (2.0 * Math.sqrt(effectiveRadius * effectiveRadius - halfHeight * halfHeight));
    }

    public float deadzoneRadius() {
        return deadzoneRadius;
    }

    public int sideCount() {
        return sideCount;
    }

    public int bottomSectorIndex() {
        return bottomSectorIndex;
    }

    public boolean hasAddSlot() {
        return hasAddSlot;
    }

    public List<Sector> sectors() {
        return sectors;
    }

    public Sector sector(int index) {
        return sectors.get(index);
    }

    public SectorQuad quadForSector(int index, boolean hovered, float radiusScale) {
        Sector sector = sectors.get(index);
        float clampedScale = Math.max(0.05f, radiusScale);
        float rIn = Math.max(4.0f, (innerRadius + (hovered ? HOVER_INNER_DELTA : 0.0f)) * clampedScale);
        float rOut = Math.max(rIn + 4.0f, (outerRadius + (hovered ? HOVER_OUTER_DELTA : 0.0f)) * clampedScale);
        float cos1 = (float) Math.cos(sector.startAngleRad());
        float sin1 = (float) Math.sin(sector.startAngleRad());
        float cos2 = (float) Math.cos(sector.endAngleRad());
        float sin2 = (float) Math.sin(sector.endAngleRad());
        return new SectorQuad(
            new MenuLayout.Point(centerX + rIn * cos1, centerY + rIn * sin1),
            new MenuLayout.Point(centerX + rOut * cos1, centerY + rOut * sin1),
            new MenuLayout.Point(centerX + rOut * cos2, centerY + rOut * sin2),
            new MenuLayout.Point(centerX + rIn * cos2, centerY + rIn * sin2)
        );
    }

    public int sectorAtPoint(double mouseX, double mouseY) {
        double dx = mouseX - centerX;
        double dy = mouseY - centerY;
        if (Math.hypot(dx, dy) < deadzoneRadius) {
            return -1;
        }
        double step = (2.0 * Math.PI) / sideCount;
        double angle = Math.atan2(dy, dx);
        double diff = normalizeRadians(angle - (Math.PI * 0.5));
        int offset = (int) Math.round(diff / step);
        return Math.floorMod(bottomSectorIndex + offset, sideCount);
    }

    private List<Sector> buildSectors(int safeEntries) {
        double step = (2.0 * Math.PI) / sideCount;
        float apothemScale = (float) Math.cos(step * 0.5);
        float midRadius = ((innerRadius + outerRadius) * 0.5f) * apothemScale;

        List<Sector> result = new ArrayList<>(sideCount);
        int entryCursor = 0;
        for (int index = 0; index < sideCount; index++) {
            double centerAngle = (Math.PI * 0.5) + (index - bottomSectorIndex) * step;
            double startAngle = centerAngle - step * 0.5;
            double endAngle = centerAngle + step * 0.5;

            float iconX = centerX + midRadius * (float) Math.cos(centerAngle);
            float iconY = centerY + midRadius * (float) Math.sin(centerAngle);

            SlotKind kind;
            int entryIndex;
            if (hasAddSlot && index == bottomSectorIndex) {
                kind = SlotKind.ADD_ACTION;
                entryIndex = -1;
            } else if (entryCursor < safeEntries) {
                kind = SlotKind.ENTRY;
                entryIndex = entryCursor++;
            } else {
                kind = SlotKind.EMPTY;
                entryIndex = -1;
            }

            result.add(new Sector(
                index,
                kind,
                entryIndex,
                index == bottomSectorIndex,
                centerAngle,
                startAngle,
                endAngle,
                iconX,
                iconY
            ));
        }
        return List.copyOf(result);
    }

    private static double normalizeRadians(double angle) {
        double twoPi = 2.0 * Math.PI;
        double wrapped = (angle + Math.PI) % twoPi;
        if (wrapped < 0.0) {
            wrapped += twoPi;
        }
        return wrapped - Math.PI;
    }

    public enum SlotKind {
        ENTRY,
        ADD_ACTION,
        EMPTY
    }

    public record Sector(
        int index,
        SlotKind kind,
        int entryIndex,
        boolean bottomEdge,
        double centerAngleRad,
        double startAngleRad,
        double endAngleRad,
        float iconCenterX,
        float iconCenterY
    ) {
    }

    public record SectorQuad(
        MenuLayout.Point innerStart,
        MenuLayout.Point outerStart,
        MenuLayout.Point outerEnd,
        MenuLayout.Point innerEnd
    ) {
    }
}
