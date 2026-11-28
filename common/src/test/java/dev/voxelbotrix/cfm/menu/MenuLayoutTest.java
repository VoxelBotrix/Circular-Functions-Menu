package dev.voxelbotrix.cfm.menu;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuLayoutTest {
    @Test
    void sideSwitchingIsReversible() {
        assertEquals(MenuLayout.Side.RIGHT, MenuLayout.Side.LEFT.opposite());
        assertEquals(MenuLayout.Side.LEFT, MenuLayout.Side.RIGHT.opposite());
        assertEquals(MenuLayout.Side.CENTER, MenuLayout.Side.LEFT.next());
        assertEquals(MenuLayout.Side.RIGHT, MenuLayout.Side.CENTER.next());
        assertEquals(MenuLayout.Side.LEFT, MenuLayout.Side.RIGHT.next());
    }

    @Test
    void leftAndRightLayoutsMirrorEachVisibleSlot() {
        MenuLayout left = new MenuLayout(1280, 720, MenuLayout.Side.LEFT);
        MenuLayout right = new MenuLayout(1280, 720, MenuLayout.Side.RIGHT);

        for (int row = 0; row < MenuInteraction.VISIBLE_ENTRY_COUNT; row++) {
            MenuLayout.Bounds leftBounds = left.boundsForVisibleRow(row);
            MenuLayout.Bounds rightBounds = right.boundsForVisibleRow(row);
            assertEquals(1280 - leftBounds.x() - leftBounds.width(), rightBounds.x());
            assertEquals(leftBounds.y(), rightBounds.y());
        }
    }

    @Test
    void polygonalChainHasSevenEqualSegmentsEqualJointAnglesAndZeroSlotOverlap() {
        for (int[] size : new int[][]{{640, 360}, {854, 480}, {1280, 720}}) {
            int width = size[0];
            int height = size[1];
            MenuLayout left = new MenuLayout(width, height, MenuLayout.Side.LEFT);
            MenuLayout right = new MenuLayout(width, height, MenuLayout.Side.RIGHT);

            List<MenuLayout.Point> leftVertices = left.polygonalChainVertices();
            List<MenuLayout.Point> rightVertices = right.polygonalChainVertices();

            assertEquals(MenuLayout.POLYGONAL_SEGMENT_COUNT + 1, leftVertices.size());
            assertEquals(8, leftVertices.size());
            assertEquals(leftVertices.size(), rightVertices.size());

            for (int index = 0; index < leftVertices.size(); index++) {
                MenuLayout.Point lv = leftVertices.get(index);
                MenuLayout.Point rv = rightVertices.get(index);
                assertEquals(width - lv.x(), rv.x(), 0.01f);
                assertEquals(lv.y(), rv.y(), 0.01f);
                if (index > 0) {
                    assertTrue(lv.y() > leftVertices.get(index - 1).y());
                }
            }

            double[] lengths = new double[MenuLayout.POLYGONAL_SEGMENT_COUNT];
            double[] angles = new double[MenuLayout.POLYGONAL_SEGMENT_COUNT];
            for (int seg = 0; seg < MenuLayout.POLYGONAL_SEGMENT_COUNT; seg++) {
                MenuLayout.Point a = leftVertices.get(seg);
                MenuLayout.Point b = leftVertices.get(seg + 1);
                double dx = b.x() - a.x();
                double dy = b.y() - a.y();
                lengths[seg] = Math.hypot(dx, dy);
                angles[seg] = Math.toDegrees(Math.atan2(dy, dx));
                assertEquals(lengths[0], lengths[seg], 0.05,
                    "All 7 segments must have equal length at " + width + "x" + height);
            }

            for (int joint = 0; joint < MenuLayout.POLYGONAL_SEGMENT_COUNT - 1; joint++) {
                double bend = Math.abs(angles[joint + 1] - angles[joint]);
                assertEquals(MenuLayout.SEGMENT_ANGLE_DEGREES, bend, 0.05,
                    "Every polygonal joint must bend by an equal angle at " + width + "x" + height);
            }

            for (int row = 0; row < MenuInteraction.VISIBLE_ENTRY_COUNT; row++) {
                MenuLayout.Bounds slot = left.boundsForVisibleRow(row);
                MenuLayout.Point v0 = leftVertices.get(row);
                MenuLayout.Point v1 = leftVertices.get(row + 1);
                double dx = v1.x() - v0.x();
                double dy = v1.y() - v0.y();
                double segLen = Math.hypot(dx, dy);
                double nx = dy / segLen;
                double ny = -dx / segLen;
                double minSignedClearance = Double.POSITIVE_INFINITY;
                for (int cx : new int[]{slot.x(), slot.x() + slot.width()}) {
                    for (int cy : new int[]{slot.y(), slot.y() + slot.height()}) {
                        double signedDist = (cx - v0.x()) * nx + (cy - v0.y()) * ny;
                        minSignedClearance = Math.min(minSignedClearance, signedDist);
                    }
                }
                assertTrue(minSignedClearance >= 14.0,
                    "Slot " + row + " too close to polygonal segment at " + width + "x" + height + ": clearance=" + minSignedClearance);

                if (row > 0) {
                    MenuLayout.Bounds prev = left.boundsForVisibleRow(row - 1);
                    double centerDist = Math.hypot(
                        (slot.x() + slot.width() * 0.5) - (prev.x() + prev.width() * 0.5),
                        (slot.y() + slot.height() * 0.5) - (prev.y() + prev.height() * 0.5)
                    );
                    assertTrue(centerDist >= MenuLayout.SLOT_SIZE + 8.0,
                        "Adjacent slots too cramped at " + width + "x" + height + ": dist=" + centerDist);
                }
            }
        }
    }

    @Test
    void hitTestContainsOnlyPointsInsideTheSlot() {
        MenuLayout.Bounds bounds = new MenuLayout(640, 480, MenuLayout.Side.LEFT).boundsForVisibleRow(3);

        assertTrue(bounds.contains(bounds.x(), bounds.y()));
        assertTrue(bounds.contains(bounds.x() + bounds.width() - 1, bounds.y() + bounds.height() - 1));
        assertFalse(bounds.contains(bounds.x() + bounds.width(), bounds.y()));
    }

    @Test
    void visibleSlotsStayInsideTheViewportAcrossGuiSizes() {
        for (int width : new int[]{1, 24, 35, 36, 120, 320, 1280}) {
            for (int height : new int[]{1, 24, 35, 36, 120, 240, 720}) {
                for (MenuLayout.Side side : MenuLayout.Side.values()) {
                    MenuLayout layout = new MenuLayout(width, height, side);
                    for (int row = 0; row < MenuInteraction.VISIBLE_ENTRY_COUNT; row++) {
                        MenuLayout.Bounds bounds = layout.boundsForVisibleRow(row);
                        assertTrue(bounds.x() >= 0 && bounds.x() <= Math.max(0, width - MenuLayout.SLOT_SIZE),
                            "x out of range for " + width + "x" + height + " " + side);
                        assertTrue(bounds.y() >= 0 && bounds.y() <= Math.max(0, height - MenuLayout.SLOT_SIZE),
                            "y out of range for " + width + "x" + height + " " + side);
                    }
                }
            }
        }
    }
}
