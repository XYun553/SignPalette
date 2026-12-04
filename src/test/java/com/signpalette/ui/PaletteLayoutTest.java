package com.signpalette.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaletteLayoutTest {

    @Test
    void standardResolutionsStrictlyAvoidCenterButtonZoneSignAndPreviewBar() {
        int[][] sizes = {
                {1920, 1080}, // 1920x1080 @ 1x
                {960, 540},   // 1920x1080 @ 2x
                {640, 360},   // 1920x1080 @ 3x & 1280x720 @ 2x & 2560x1440 @ 4x
                {480, 270},   // 1920x1080 @ 4x
                {1280, 720},  // 1280x720 @ 1x & 2560x1440 @ 2x
                {853, 480},   // 2560x1440 @ 3x
                {533, 300},   // 1600x900 @ 3x
                {426, 240},   // 1280x720 @ 3x (auto-collapse under strict ±116px exclusion)
                {320, 180},   // 1280x720 @ 4x (auto-collapse)
                {284, 160}    // 854x480 @ 3x (auto-collapse)
        };

        for (int[] size : sizes) {
            int w = size[0];
            int h = size[1];
            int centerX = w / 2;
            PaletteLayout.Rect centerButton = new PaletteLayout.Rect(centerX - 100, h / 4 + 144, 200, 20);

            for (boolean hanging : new boolean[]{false, true}) {
                for (boolean gradient : new boolean[]{false, true}) {
                    PaletteLayout layout = PaletteLayout.compute(w, h, hanging, false, gradient);
                    String ctx = w + "x" + h + " hanging=" + hanging + " gradient=" + gradient;

                    PaletteLayout.Rect preview = layout.previewBar();
                    // Preview bar width <= 196, below lifted title (y=22..31), and >= 6px above sign board top
                    assertTrue(preview.width() <= PaletteLayout.MAX_PREVIEW_WIDTH, ctx);
                    assertTrue(preview.y() > PaletteLayout.TITLE_BOTTOM_WITH_PREVIEW, ctx);
                    assertTrue(layout.signSafeZone().y() - preview.bottom() >= PaletteLayout.MIN_PREVIEW_SIGN_GAP, ctx);

                    if (layout.panelsVisible()) {
                        PaletteLayout.Rect left = layout.leftPanel();
                        PaletteLayout.Rect right = layout.rightPanel();

                        // Stay within screen bounds & clear top-left HUD (y >= 22)
                        assertTrue(left.x() >= 0, ctx);
                        assertTrue(right.right() <= w, ctx);
                        assertTrue(left.y() >= PaletteLayout.TOP_SAFE_MARGIN, ctx);
                        assertTrue(right.y() >= PaletteLayout.TOP_SAFE_MARGIN, ctx);
                        assertTrue(left.bottom() <= h, ctx);
                        assertTrue(right.bottom() <= h, ctx);

                        // Hard horizontal exclusion: [centerX - 100, centerX + 100] + 16px margin = ±116px
                        assertTrue(left.right() <= centerX - 116, ctx + " leftRight=" + left.right());
                        assertTrue(right.x() >= centerX + 116, ctx + " rightLeft=" + right.x());

                        // Direct non-intersection assertions against vanilla Done/Cancel button zone & sign
                        assertFalse(left.intersects(centerButton), ctx);
                        assertFalse(right.intersects(centerButton), ctx);
                        assertFalse(left.intersects(layout.signSafeZone()), ctx);
                        assertFalse(right.intersects(layout.signSafeZone()), ctx);

                        // Preview bar stays strictly inside corridor with >= 10px side padding
                        assertFalse(preview.intersects(left), ctx);
                        assertFalse(preview.intersects(right), ctx);
                        assertTrue(preview.x() - left.right() >= PaletteLayout.MIN_PREVIEW_SIDE_GAP, ctx);
                        assertTrue(right.x() - preview.right() >= PaletteLayout.MIN_PREVIEW_SIDE_GAP, ctx);

                        // Internal widgets remain strictly inside their parent panels
                        assertTrue(layout.modeSwitch().right() <= left.right(), ctx);
                        assertTrue(layout.insertButton().right() <= left.right(), ctx);
                        assertTrue(layout.presetGrid().bottom() <= left.bottom(), ctx);
                        if (layout.showRecentRow()) {
                            assertTrue(layout.recentRow().bottom() <= left.bottom(), ctx);
                        }
                        if (gradient) {
                            assertTrue(layout.gradEndSlot().right() <= left.right(), ctx);
                            assertTrue(layout.gradPreviewBar().bottom() < layout.hexInput().y(), ctx);
                        }
                        assertTrue(layout.copyAllButton().right() <= right.right(), ctx);
                        assertTrue(layout.collapseButton().bottom() <= right.bottom(), ctx);
                        assertTrue(layout.collapseButton().right() <= right.right(), ctx);
                    }
                }
            }
        }
    }

    @Test
    void commonDesktopScalesKeepPanelsVisibleAndAboveDoneButton() {
        int[][] visibleAndAboveDone = {
                {960, 540}, // 1080p @ 2x
                {640, 360}, // 1080p @ 3x / 720p @ 2x
                {480, 270}  // 1080p @ 4x (compact)
        };
        for (int[] size : visibleAndAboveDone) {
            for (boolean gradient : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(size[0], size[1], false, false, gradient);
                String ctx = size[0] + "x" + size[1] + " gradient=" + gradient;
                assertTrue(layout.canFitPanels(), ctx);
                assertTrue(layout.panelsVisible(), ctx);
                assertTrue(layout.doneButtonTop() - layout.leftPanel().bottom() >= PaletteLayout.MIN_DONE_CLEARANCE,
                        ctx + " leftBottom=" + layout.leftPanel().bottom() + " doneTop=" + layout.doneButtonTop());
                assertTrue(layout.doneButtonTop() - layout.rightPanel().bottom() >= PaletteLayout.MIN_DONE_CLEARANCE,
                        ctx + " rightBottom=" + layout.rightPanel().bottom() + " doneTop=" + layout.doneButtonTop());
            }
        }
    }

    @Test
    void ultraNarrowScreensAutoCollapseCleanly() {
        PaletteLayout hd3x = PaletteLayout.compute(426, 240, false, false, false);
        assertEquals(PaletteLayout.Mode.AUTO_COLLAPSED, hd3x.mode());
        assertFalse(hd3x.canFitPanels());
        assertFalse(hd3x.panelsVisible());

        PaletteLayout hd4x = PaletteLayout.compute(320, 180, false, false, true);
        assertEquals(PaletteLayout.Mode.AUTO_COLLAPSED, hd4x.mode());
        assertFalse(hd4x.panelsVisible());
    }

    @Test
    void userCollapsedHidesSidePanelsWhileKeepingTogglePillOnScreen() {
        PaletteLayout layout = PaletteLayout.compute(640, 360, false, true, false);
        assertTrue(layout.canFitPanels());
        assertFalse(layout.panelsVisible());
        assertTrue(layout.togglePill().x() >= 0);
        assertTrue(layout.togglePill().right() <= 640);
    }
}
