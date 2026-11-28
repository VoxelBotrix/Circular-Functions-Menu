package dev.voxelbotrix.cfm.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CfmThemeTest {
    @Test
    void marqueeOffsetIsZeroWhenTextFitsOrMaxWidthInvalid() {
        assertEquals(0, CfmTheme.computeMarqueeOffsetPx(60, 80, 2_000_000_000L));
        assertEquals(0, CfmTheme.computeMarqueeOffsetPx(80, 80, 2_000_000_000L));
        assertEquals(0, CfmTheme.computeMarqueeOffsetPx(120, 0, 2_000_000_000L));
    }

    @Test
    void marqueePausesInitiallyThenScrollsRightToLeftWithinCycleBounds() {
        int textWidth = 120;
        int maxWidth = 60;
        int cyclePx = textWidth + CfmTheme.MARQUEE_GAP_PX;

        assertEquals(0, CfmTheme.computeMarqueeOffsetPx(textWidth, maxWidth, 0L));
        assertEquals(0, CfmTheme.computeMarqueeOffsetPx(textWidth, maxWidth, 700_000_000L));

        int offsetAt1s = CfmTheme.computeMarqueeOffsetPx(textWidth, maxWidth, 1_000_000_000L);
        int offsetAt2s = CfmTheme.computeMarqueeOffsetPx(textWidth, maxWidth, 2_000_000_000L);
        assertTrue(offsetAt1s > 0, "Expected marquee to start moving after pause");
        assertTrue(offsetAt2s > offsetAt1s, "Expected marquee offset to increase smoothly over time");
        assertTrue(offsetAt2s <= cyclePx, "Expected marquee offset to stay within cycle bounds");
    }
}
