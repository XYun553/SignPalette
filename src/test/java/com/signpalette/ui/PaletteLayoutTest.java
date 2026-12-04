package com.signpalette.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaletteLayoutTest {

    @Test
    void standardResolutionsNeverOverlapSignOrDoneButton() {
        int[][] sizes = {
                {1920, 1080}, // 1080p @ 1x
                {960, 540},   // 1080p @ 2x
                {640, 360},   // 1080p @ 3x / 720p @ 2x
                {480, 270},   // 1080p @ 4x
                {427, 240},   // 854x480 @ 2x
                {426, 240},   // 720p @ 3x
                {384, 216},   // tiny narrow
                {284, 160}    // 854x480 @ 3x (auto collapse)
        };

        for (int[] size : sizes) {
            for (boolean hanging : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(size[0], size[1], hanging, false);
                String ctx = size[0] + "x" + size[1] + " hanging=" + hanging;

                // Preview bar never crosses title (y<=49) or sign top
                assertTrue(layout.previewBar().y() >= 50, ctx);
                assertTrue(layout.previewBar().bottom() <= layout.signSafeZone().y(), ctx);

                if (layout.panelsVisible()) {
                    PaletteLayout.Rect left = layout.leftPanel();
                    PaletteLayout.Rect right = layout.rightPanel();
                    PaletteLayout.Rect sign = layout.signSafeZone();

                    assertTrue(left.x() >= 0, ctx);
                    assertTrue(right.right() <= size[0], ctx);
                    assertTrue(left.y() >= 0, ctx);
                    assertTrue(right.y() >= 0, ctx);

                    // Horizontal clearance from sign safe zone >= 16px
                    assertTrue(sign.x() - left.right() >= PaletteLayout.MIN_SIGN_GAP, ctx);
                    assertTrue(right.x() - sign.right() >= PaletteLayout.MIN_SIGN_GAP, ctx);

                    // Vertical clearance above vanilla Done button >= 8px
                    assertTrue(layout.doneButtonTop() - left.bottom() >= PaletteLayout.MIN_DONE_CLEARANCE, ctx);
                    assertTrue(layout.doneButtonTop() - right.bottom() >= PaletteLayout.MIN_DONE_CLEARANCE, ctx);

                    // Preview bar does not overlap side panels
                    assertFalse(layout.previewBar().intersects(left), ctx);
                    assertFalse(layout.previewBar().intersects(right), ctx);

                    // Internal widgets stay strictly inside their panels
                    assertTrue(layout.recentRow().bottom() <= left.bottom(), ctx);
                    assertTrue(layout.collapseButton().bottom() <= right.bottom(), ctx);
                }
            }
        }
    }

    @Test
    void narrowScreenAutoCollapsesAndDefaultWindowFits() {
        PaletteLayout defaultWin = PaletteLayout.compute(427, 240, false, false);
        assertTrue(defaultWin.canFitPanels());
        assertTrue(defaultWin.panelsVisible());

        PaletteLayout fullHd2x = PaletteLayout.compute(960, 540, false, false);
        assertEquals(PaletteLayout.Mode.FULL, fullHd2x.mode());
        assertTrue(fullHd2x.showSectionLabels());

        PaletteLayout tiny = PaletteLayout.compute(284, 160, false, false);
        assertEquals(PaletteLayout.Mode.AUTO_COLLAPSED, tiny.mode());
        assertFalse(tiny.canFitPanels());
        assertFalse(tiny.panelsVisible());
    }

    @Test
    void userCollapsedHidesSidePanelsWhileKeepingTogglePillOnScreen() {
        PaletteLayout layout = PaletteLayout.compute(640, 360, false, true);
        assertTrue(layout.canFitPanels());
        assertFalse(layout.panelsVisible());
        assertTrue(layout.togglePill().x() >= 0);
        assertTrue(layout.togglePill().right() <= 640);
    }
}
