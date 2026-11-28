package dev.voxelbotrix.cfm.menu;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.api.ActionAvailability;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CfmMenuOverlayTest {
    @Test
    void holdModeStaysOpenOnRepeatedClicksNeverRunsOnReleaseAndRemembersFocus() {
        AtomicInteger dropRuns = new AtomicInteger();
        AtomicInteger swapRuns = new AtomicInteger();
        AtomicInteger closeCount = new AtomicInteger();
        List<MenuEntry> entries = List.of(
            new MenuEntry("Jump", "cfm:keybind", traceId -> ActionOutcome.SUCCESS),
            new MenuEntry("Swap Hands", "cfm:keybind", traceId -> {
                swapRuns.incrementAndGet();
                return ActionOutcome.SUCCESS;
            }),
            new MenuEntry("Drop Item", "cfm:keybind", traceId -> {
                dropRuns.incrementAndGet();
                return ActionOutcome.SUCCESS;
            })
        );

        CfmMenuOverlay overlay = new CfmMenuOverlay();
        CfmMenuOverlay.Callbacks callbacks = new CfmMenuOverlay.Callbacks(
            closeCount::incrementAndGet,
            side -> {},
            category -> {},
            (category, idx) -> {},
            result -> {},
            category -> entries,
            () -> false
        );

        overlay.open(entries, MenuActivationState.Mode.HOLD, MenuLayout.Side.LEFT, "main", "Global", callbacks);
        assertTrue(overlay.onMouseScroll(-1));
        assertTrue(overlay.onMouseScroll(-1));

        assertTrue(overlay.onLeftClick(false));
        assertTrue(overlay.isActive());
        assertEquals(1, dropRuns.get());

        assertTrue(overlay.onLeftClick(false));
        assertTrue(overlay.isActive());
        assertEquals(2, dropRuns.get());
        assertEquals(0, closeCount.get());

        assertTrue(overlay.onMouseScroll(1));
        overlay.closeFromHoldRelease();
        assertFalse(overlay.isActive());
        assertEquals(1, closeCount.get());
        assertEquals(0, swapRuns.get());
        assertEquals(2, dropRuns.get());

        overlay.open(entries, MenuActivationState.Mode.HOLD, MenuLayout.Side.LEFT, "main", "Global", callbacks);
        assertTrue(overlay.onLeftClick(false));
        assertEquals(1, swapRuns.get());
        assertEquals(2, dropRuns.get());
    }

    @Test
    void toggleModeClosesImmediatelyAfterClickingAction() {
        AtomicInteger runs = new AtomicInteger();
        AtomicReference<String> closed = new AtomicReference<>("");
        List<MenuEntry> entries = List.of(
            new MenuEntry("Jump", "cfm:keybind", traceId -> {
                runs.incrementAndGet();
                return ActionOutcome.SUCCESS;
            })
        );

        CfmMenuOverlay overlay = new CfmMenuOverlay();
        CfmMenuOverlay.Callbacks callbacks = new CfmMenuOverlay.Callbacks(
            () -> closed.set("closed"),
            side -> {},
            category -> {},
            (category, idx) -> {},
            result -> {},
            category -> entries,
            () -> false
        );

        overlay.open(entries, MenuActivationState.Mode.TOGGLE, MenuLayout.Side.LEFT, "main", "Global", callbacks);
        assertTrue(overlay.onLeftClick(false));
        assertFalse(overlay.isActive());
        assertEquals("closed", closed.get());
        assertEquals(1, runs.get());
    }

    @Test
    void openAndCategorySlideAnimationsEaseOutInSideAwareDirections() {
        List<MenuEntry> rootEntries = List.of(
            new MenuEntry("Automation", BuiltinActionIds.CATEGORY, traceId -> ActionOutcome.SUCCESS, "", ActionAvailability.availableNow(), false, "Automation")
        );
        List<MenuEntry> automationEntries = List.of(
            new MenuEntry("Jump", BuiltinActionIds.KEYBIND, traceId -> ActionOutcome.SUCCESS)
        );

        CfmMenuOverlay overlay = new CfmMenuOverlay();
        CfmMenuOverlay.Callbacks callbacks = new CfmMenuOverlay.Callbacks(
            () -> {},
            side -> {},
            category -> {},
            (category, idx) -> {},
            result -> {},
            category -> "Automation".equals(category) ? automationEntries : rootEntries,
            () -> false
        );

        overlay.open(rootEntries, MenuActivationState.Mode.HOLD, MenuLayout.Side.LEFT, "main", "Global", callbacks);
        assertTrue(overlay.currentSlideOffsetPx(System.nanoTime()) < 0.0f);
        assertEquals(0.0f, overlay.currentSlideOffsetPx(System.nanoTime() + CfmMenuOverlay.CATEGORY_SLIDE_DURATION_NANOS + 1_000_000L), 0.001f);

        overlay.open(rootEntries, MenuActivationState.Mode.HOLD, MenuLayout.Side.RIGHT, "main", "Global", callbacks);
        assertTrue(overlay.currentSlideOffsetPx(System.nanoTime()) > 0.0f);
        assertEquals(0.0f, overlay.currentSlideOffsetPx(System.nanoTime() + CfmMenuOverlay.CATEGORY_SLIDE_DURATION_NANOS + 1_000_000L), 0.001f);

        overlay.open(rootEntries, MenuActivationState.Mode.HOLD, MenuLayout.Side.LEFT, "main", "Global", callbacks);
        long t0 = 5_000_000_000L;
        overlay.startCategorySlide(true, t0);
        assertEquals(-CfmMenuOverlay.ENTER_SLIDE_DISTANCE_PX, overlay.currentSlideOffsetPx(t0), 0.001f);
        float midEnterLeft = overlay.currentSlideOffsetPx(t0 + CfmMenuOverlay.CATEGORY_SLIDE_DURATION_NANOS / 2);
        assertEquals(-CfmMenuOverlay.ENTER_SLIDE_DISTANCE_PX * 0.125f, midEnterLeft, 0.01f);
        assertEquals(0.0f, overlay.currentSlideOffsetPx(t0 + CfmMenuOverlay.CATEGORY_SLIDE_DURATION_NANOS), 0.001f);

        overlay.startCategorySlide(false, t0);
        assertEquals(CfmMenuOverlay.BACK_SLIDE_DISTANCE_PX, overlay.currentSlideOffsetPx(t0), 0.001f);
        assertEquals(0.0f, overlay.currentSlideOffsetPx(t0 + CfmMenuOverlay.CATEGORY_SLIDE_DURATION_NANOS), 0.001f);

        overlay.switchSide();
        overlay.startCategorySlide(true, t0);
        assertEquals(CfmMenuOverlay.ENTER_SLIDE_DISTANCE_PX, overlay.currentSlideOffsetPx(t0), 0.001f);
        overlay.startCategorySlide(false, t0);
        assertEquals(-CfmMenuOverlay.BACK_SLIDE_DISTANCE_PX, overlay.currentSlideOffsetPx(t0), 0.001f);

        assertTrue(overlay.onLeftClick(false));
        assertEquals("Automation", overlay.currentCategory());
        assertTrue(overlay.currentSlideOffsetPx(System.nanoTime()) > 0.0f);

        assertTrue(overlay.onRightClick());
        assertEquals("main", overlay.currentCategory());
        assertTrue(overlay.currentSlideOffsetPx(System.nanoTime()) < 0.0f);
    }
}
