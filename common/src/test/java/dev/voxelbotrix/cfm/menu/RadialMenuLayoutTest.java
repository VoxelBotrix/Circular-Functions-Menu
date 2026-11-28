package dev.voxelbotrix.cfm.menu;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RadialMenuLayoutTest {
    @Test
    void sideCountStartsAtSixGrowsWithEntriesAndCapsAtTwelve() {
        for (int entries = 0; entries <= 5; entries++) {
            assertEquals(6, RadialMenuLayout.computeSideCount(entries), "entries=" + entries);
        }
        assertEquals(7, RadialMenuLayout.computeSideCount(6));
        assertEquals(8, RadialMenuLayout.computeSideCount(7));
        assertEquals(9, RadialMenuLayout.computeSideCount(8));
        assertEquals(10, RadialMenuLayout.computeSideCount(9));
        assertEquals(11, RadialMenuLayout.computeSideCount(10));
        assertEquals(12, RadialMenuLayout.computeSideCount(11));
        assertEquals(12, RadialMenuLayout.computeSideCount(12));
        assertEquals(12, RadialMenuLayout.computeSideCount(20));
    }

    @Test
    void bottomAddEdgeIsAlwaysPerfectlyHorizontalAcrossAllPolygonSizes() {
        for (int entries = 0; entries <= 11; entries++) {
            RadialMenuLayout layout = new RadialMenuLayout(854, 480, entries);
            assertTrue(layout.hasAddSlot(), "entries=" + entries);

            RadialMenuLayout.Sector bottom = layout.sector(layout.bottomSectorIndex());
            assertTrue(bottom.bottomEdge());
            assertEquals(RadialMenuLayout.SlotKind.ADD_ACTION, bottom.kind(), "entries=" + entries);

            RadialMenuLayout.SectorQuad quad = layout.quadForSector(bottom.index(), false, 1.0f);
            assertEquals(quad.innerStart().y(), quad.innerEnd().y(), 0.01f,
                "Inner bottom edge must be horizontal for entries=" + entries);
            assertEquals(quad.outerStart().y(), quad.outerEnd().y(), 0.01f,
                "Outer bottom edge must be horizontal for entries=" + entries);
            assertTrue(quad.outerStart().y() > layout.centerY(),
                "Bottom edge must lie below center for entries=" + entries);

            Set<Integer> mappedEntries = new HashSet<>();
            int addCount = 0;
            for (RadialMenuLayout.Sector sector : layout.sectors()) {
                if (sector.kind() == RadialMenuLayout.SlotKind.ADD_ACTION) {
                    addCount++;
                } else if (sector.kind() == RadialMenuLayout.SlotKind.ENTRY) {
                    assertTrue(mappedEntries.add(sector.entryIndex()));
                }
            }
            assertEquals(1, addCount, "Exactly one Add sector expected for entries=" + entries);
            assertEquals(entries, mappedEntries.size(), "All entries must be mapped for entries=" + entries);
        }
    }

    @Test
    void twelveOrMoreEntriesCapAtTwelveEntrySectorsWithNoAddSector() {
        for (int entries : new int[]{12, 15}) {
            RadialMenuLayout layout = new RadialMenuLayout(1280, 720, entries);
            assertEquals(12, layout.sideCount());
            assertFalse(layout.hasAddSlot());

            Set<Integer> mapped = new HashSet<>();
            for (RadialMenuLayout.Sector sector : layout.sectors()) {
                assertEquals(RadialMenuLayout.SlotKind.ENTRY, sector.kind());
                assertTrue(mapped.add(sector.entryIndex()));
            }
            assertEquals(12, mapped.size());

            RadialMenuLayout.SectorQuad bottomQuad = layout.quadForSector(layout.bottomSectorIndex(), false, 1.0f);
            assertEquals(bottomQuad.outerStart().y(), bottomQuad.outerEnd().y(), 0.01f);
        }
    }

    @Test
    void allPolygonEdgesHaveEqualLengthAndHitTestResolvesEverySectorMidpoint() {
        for (int entries = 0; entries <= 12; entries++) {
            RadialMenuLayout layout = new RadialMenuLayout(854, 480, entries);
            assertEquals(-1, layout.sectorAtPoint(layout.centerX(), layout.centerY()));

            RadialMenuLayout.SectorQuad first = layout.quadForSector(0, false, 1.0f);
            double expectedOuterLen = Math.hypot(
                first.outerEnd().x() - first.outerStart().x(),
                first.outerEnd().y() - first.outerStart().y()
            );

            for (int i = 0; i < layout.sideCount(); i++) {
                RadialMenuLayout.Sector sector = layout.sector(i);
                RadialMenuLayout.SectorQuad quad = layout.quadForSector(i, false, 1.0f);
                double outerLen = Math.hypot(
                    quad.outerEnd().x() - quad.outerStart().x(),
                    quad.outerEnd().y() - quad.outerStart().y()
                );
                assertEquals(expectedOuterLen, outerLen, 0.05,
                    "All polygon outer edges must match length for entries=" + entries);
                assertEquals(i, layout.sectorAtPoint(sector.iconCenterX(), sector.iconCenterY()),
                    "Hit-test must resolve sector " + i + " for entries=" + entries);
            }
        }
    }

    @Test
    void centerHubInscribedBoxStaysStrictlyInsideInnerPolygonAcrossAllSizes() {
        float boxHeight = 36.0f;
        float margin = 6.0f;
        for (int entries = 0; entries <= 12; entries++) {
            RadialMenuLayout layout = new RadialMenuLayout(854, 480, entries);
            float maxWidth = layout.maxInscribedBoxWidth(boxHeight, margin);
            assertTrue(maxWidth >= 100.0f, "Inner ring should comfortably hold center labels for entries=" + entries);
            double cornerRadius = Math.hypot(maxWidth * 0.5, boxHeight * 0.5);
            assertTrue(cornerRadius <= layout.innerApothem() - margin + 0.01f,
                "Center box corners must remain inside inner polygon apothem for entries=" + entries);
        }
    }
}
