package com.signpalette.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaletteLayoutTest {

    @Test
    void standardAndHighScaleResolutionsSatisfyStrictNonOverlapInvariants() {
        int[][] sizes = {
                {1920, 1080}, // 1920x1080 @ 1x
                {1280, 720},  // 1280x720 @ 1x & 2560x1440 @ 2x
                {960, 540},   // 1920x1080 @ 2x
                {853, 480},   // 2560x1440 @ 3x
                {640, 360},   // 1920x1080 @ 3x & 1280x720 @ 2x & 2560x1440 @ 4x
                {533, 300},   // 1600x900 @ 3x
                {512, 288},   // 2560x1440 @ 5x
                {480, 270},   // 1920x1080 @ 4x
                {426, 240},   // 2560x1440 @ 6x & 1280x720 @ 3x
                {384, 216},   // 1920x1080 @ 5x
                {320, 180},   // 1920x1080 @ 6x & 1280x720 @ 4x
                {284, 160}    // 854x480 @ 3x
        };

        for (int[] size : sizes) {
            int w = size[0];
            int h = size[1];
            PaletteLayout.Rect bottomButton = PaletteLayout.defaultBottomButtonsBounds(w, h);

            for (boolean hanging : new boolean[]{false, true}) {
                for (boolean gradient : new boolean[]{false, true}) {
                    PaletteLayout layout = PaletteLayout.compute(w, h, hanging, false, gradient, bottomButton);
                    String ctx = w + "x" + h + " hanging=" + hanging + " gradient=" + gradient + " mode=" + layout.mode();

                    // All listed real-world desktop resolutions & 1x-6x GUI scales must remain usable (never locked out)
                    assertTrue(layout.canFitPanels(), "Must not lock out user: " + ctx);
                    assertTrue(layout.panelsVisible(), "Panels must be visible when not user-collapsed: " + ctx);

                    assertTogglePillInBounds(layout.togglePill(), w, h, ctx);
                    assertPreviewBarValid(layout, w, ctx);

                    if (layout.isDualPanel()) {
                        assertDualPanelGeometry(layout, w, h, gradient, bottomButton, ctx);
                    } else if (layout.isUnifiedPanel()) {
                        assertUnifiedPanelGeometry(layout, w, h, gradient, bottomButton, ctx);
                    } else {
                        fail("Unexpected mode: " + ctx);
                    }
                }
            }
        }
    }

    @Test
    void twoKAt5xOpensDualPanelsCleanlyAboveDoneButton() {
        for (boolean hanging : new boolean[]{false, true}) {
            for (boolean gradient : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(512, 288, hanging, false, gradient);
                String ctx = "512x288 hanging=" + hanging + " gradient=" + gradient;
                assertTrue(layout.canFitPanels(), ctx);
                assertTrue(layout.panelsVisible(), ctx);
                assertTrue(layout.isDualPanel(), ctx + " mode=" + layout.mode());
                assertTrue(layout.leftPanel().bottom() <= layout.doneButtonTop() - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT, ctx);
                assertTrue(layout.rightPanel().bottom() <= layout.doneButtonTop() - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT, ctx);
                assertEquals(0, layout.leftMaxScroll(), "Should fit without scrolling at 2K@5x: " + ctx);
                assertEquals(0, layout.rightMaxScroll(), "Right panel should fit without scrolling at 2K@5x: " + ctx);
            }
        }
    }

    @Test
    void twoKAt6xMustExpandDualPanelsWithoutLockoutOrScroll() {
        int w = 426;
        int h = 240;
        int centerX = w / 2;
        PaletteLayout.Rect doneBtn = PaletteLayout.defaultBottomButtonsBounds(w, h);

        for (boolean hanging : new boolean[]{false, true}) {
            for (boolean gradient : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(w, h, hanging, false, gradient, doneBtn);
                String ctx = "426x240 (2K@6x) hanging=" + hanging + " gradient=" + gradient;

                assertEquals(PaletteLayout.Mode.COMPACT, layout.mode(), ctx);
                assertTrue(layout.canFitPanels(), ctx);
                assertTrue(layout.panelsVisible(), ctx);
                assertTrue(layout.isDualPanel(), ctx);

                PaletteLayout.Rect left = layout.leftPanel();
                PaletteLayout.Rect right = layout.rightPanel();
                PaletteLayout.Rect preview = layout.previewBar();

                // Strictly above bottom Done button by >= 6px
                assertTrue(left.bottom() <= doneBtn.y() - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT,
                        ctx + " leftBottom=" + left.bottom() + " doneTop=" + doneBtn.y());
                assertTrue(right.bottom() <= doneBtn.y() - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT,
                        ctx + " rightBottom=" + right.bottom() + " doneTop=" + doneBtn.y());

                // Horizontally outside sign safe zone [centerX - 58, centerX + 58] + >= 8px gap
                assertTrue(left.right() <= centerX - PaletteLayout.SIGN_CLEAR_HALF_WIDTH,
                        ctx + " leftRight=" + left.right());
                assertTrue(right.x() >= centerX + PaletteLayout.SIGN_CLEAR_HALF_WIDTH,
                        ctx + " rightLeft=" + right.x());

                // SV picker retains comfortable height and all controls fit inside ~188px height without overflow
                assertTrue(layout.svBox().height() >= PaletteLayout.MIN_SV_HEIGHT_COMPACT,
                        ctx + " svH=" + layout.svBox().height());
                assertEquals(0, layout.leftMaxScroll(), ctx);
                assertEquals(0, layout.rightMaxScroll(), ctx);

                // Preview bar fits cleanly between left and right panels with >= 6px gap on both sides
                assertTrue(preview.width() >= 116 && preview.width() <= 136, ctx + " previewW=" + preview.width());
                assertTrue(preview.x() - left.right() >= PaletteLayout.MIN_PREVIEW_SIDE_GAP_COMPACT, ctx);
                assertTrue(right.x() - preview.right() >= PaletteLayout.MIN_PREVIEW_SIDE_GAP_COMPACT, ctx);
                assertFalse(preview.intersects(left), ctx);
                assertFalse(preview.intersects(right), ctx);
                assertFalse(left.intersects(doneBtn), ctx);
                assertFalse(right.intersects(doneBtn), ctx);
                assertFalse(left.intersects(layout.signSafeZone()), ctx);
                assertFalse(right.intersects(layout.signSafeZone()), ctx);
            }
        }
    }

    @Test
    void fullHdAt5xExpandsCleanlyWithoutLockout() {
        int w = 384;
        int h = 216;
        PaletteLayout.Rect doneBtn = PaletteLayout.defaultBottomButtonsBounds(w, h);

        for (boolean hanging : new boolean[]{false, true}) {
            for (boolean gradient : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(w, h, hanging, false, gradient, doneBtn);
                String ctx = "384x216 (1080p@5x) hanging=" + hanging + " gradient=" + gradient;
                assertNotEquals(PaletteLayout.Mode.AUTO_COLLAPSED, layout.mode(), ctx);
                assertTrue(layout.canFitPanels(), ctx);
                assertTrue(layout.panelsVisible(), ctx);
                assertTrue(layout.isDualPanel() || layout.isUnifiedPanel(), ctx);
                // Actually fits dual compact panels cleanly at 384x216
                assertTrue(layout.isDualPanel(), ctx + " expected dual compact panels");
                assertDualPanelGeometry(layout, w, h, gradient, doneBtn, ctx);
            }
        }
    }

    @Test
    void fullHdAt6xFallsBackToUnifiedTabbedPanelWithoutLockout() {
        int w = 320;
        int h = 180;
        PaletteLayout.Rect doneBtn = PaletteLayout.defaultBottomButtonsBounds(w, h);

        for (boolean hanging : new boolean[]{false, true}) {
            for (boolean gradient : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(w, h, hanging, false, gradient, doneBtn);
                String ctx = "320x180 (1080p@6x) hanging=" + hanging + " gradient=" + gradient;

                assertEquals(PaletteLayout.Mode.UNIFIED_SINGLE, layout.mode(), ctx);
                assertTrue(layout.isUnifiedPanel(), ctx);
                assertTrue(layout.canFitPanels(), ctx);
                assertTrue(layout.panelsVisible(), ctx);

                assertUnifiedPanelGeometry(layout, w, h, gradient, doneBtn, ctx);

                // In gradient mode at 180px height, scrolling keeps every control reachable without overflowing frame
                if (gradient) {
                    assertTrue(layout.leftMaxScroll() > 0, ctx + " expected scrollable palette body");
                    PaletteLayout scrolled = layout.withLeftScroll(layout.leftMaxScroll());
                    assertTrue(scrolled.presetGrid().bottom() <= layout.leftViewport().bottom(), ctx);
                    assertTrue(scrolled.presetGrid().y() >= layout.leftViewport().y() - scrolled.presetGrid().height(), ctx);
                }
            }
        }
    }

    @Test
    void dynamicBottomButtonsShiftAndScrollOrAvoidHorizontally() {
        // Case 1: Mod raises Done/Cancel buttons to y=160 on 426x240 -> stays strictly above y=154 via internal scroll
        PaletteLayout.Rect raisedButtons = new PaletteLayout.Rect(113, 160, 200, 20);
        PaletteLayout raised = PaletteLayout.compute(426, 240, false, false, true, raisedButtons);
        assertTrue(raised.isDualPanel());
        assertEquals(160, raised.doneButtonTop());
        assertTrue(raised.leftPanel().bottom() <= 160 - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT);
        assertTrue(raised.rightPanel().bottom() <= 160 - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT);
        assertFalse(raised.leftPanel().intersects(raisedButtons));
        assertFalse(raised.rightPanel().intersects(raisedButtons));
        assertTrue(raised.leftMaxScroll() > 0, "Should enable vertical scroll when height is tightened to 146px");

        // Case 2: Extreme bottom button placed at y=85 on 800x260 -> forces Tier-2 downward extension with ±108px exclusion
        PaletteLayout.Rect veryHighWideButtons = new PaletteLayout.Rect(290, 85, 220, 20);
        PaletteLayout beside = PaletteLayout.compute(800, 260, false, false, false, veryHighWideButtons);
        assertTrue(beside.isDualPanel());
        assertTrue(beside.leftPanel().right() <= veryHighWideButtons.x() - PaletteLayout.BOTTOM_BUTTON_SIDE_GAP);
        assertTrue(beside.rightPanel().x() >= veryHighWideButtons.right() + PaletteLayout.BOTTOM_BUTTON_SIDE_GAP);
        assertFalse(beside.leftPanel().intersects(veryHighWideButtons));
        assertFalse(beside.rightPanel().intersects(veryHighWideButtons));
    }

    @Test
    void spaciousDesktopScalesRetainGenerousWideExclusionAndHudClearance() {
        int[][] wideSizes = {
                {1920, 1080},
                {1280, 720},
                {960, 540},
                {853, 480},
                {640, 360}
        };
        for (int[] size : wideSizes) {
            int w = size[0];
            int h = size[1];
            int centerX = w / 2;
            for (boolean gradient : new boolean[]{false, true}) {
                PaletteLayout layout = PaletteLayout.compute(w, h, false, false, gradient);
                String ctx = w + "x" + h + " gradient=" + gradient;
                assertTrue(layout.isDualPanel(), ctx);
                assertTrue(layout.leftPanel().y() >= PaletteLayout.TOP_SAFE_MARGIN, ctx);
                assertTrue(layout.rightPanel().y() >= PaletteLayout.TOP_SAFE_MARGIN, ctx);
                assertTrue(layout.leftPanel().right() <= centerX - PaletteLayout.CENTER_SAFE_HALF_WIDTH, ctx);
                assertTrue(layout.rightPanel().x() >= centerX + PaletteLayout.CENTER_SAFE_HALF_WIDTH, ctx);
                assertTrue(layout.doneButtonTop() - layout.leftPanel().bottom() >= PaletteLayout.MIN_DONE_CLEARANCE, ctx);
                assertTrue(layout.doneButtonTop() - layout.rightPanel().bottom() >= PaletteLayout.MIN_DONE_CLEARANCE, ctx);
            }
        }
    }

    @Test
    void collapsedTogglePillRespectsRightEdgeMarginAcrossAllScales() {
        int[][] sizes = {{1920, 1080}, {640, 360}, {512, 288}, {426, 240}, {384, 216}, {320, 180}};
        for (int[] size : sizes) {
            PaletteLayout layout = PaletteLayout.compute(size[0], size[1], false, true, false);
            String ctx = size[0] + "x" + size[1];
            assertTrue(layout.canFitPanels(), ctx);
            assertFalse(layout.panelsVisible(), ctx);
            assertTogglePillInBounds(layout.togglePill(), size[0], size[1], ctx);
            assertFalse(layout.togglePill().intersects(layout.previewBar()), ctx);
        }
    }

    @Test
    void impossiblyTinyViewportAutoCollapsesSafelyWithoutThrowing() {
        PaletteLayout tiny = PaletteLayout.compute(120, 70, false, false, true);
        assertEquals(PaletteLayout.Mode.AUTO_COLLAPSED, tiny.mode());
        assertFalse(tiny.canFitPanels());
        assertFalse(tiny.panelsVisible());
    }

    private static void assertTogglePillInBounds(PaletteLayout.Rect pill, int w, int h, String ctx) {
        assertFalse(pill.isEmpty(), ctx);
        assertTrue(pill.x() >= PaletteLayout.TOGGLE_PILL_EDGE_MARGIN, ctx + " pillX=" + pill.x());
        assertTrue(pill.right() <= w - PaletteLayout.TOGGLE_PILL_EDGE_MARGIN, ctx + " pillRight=" + pill.right());
        assertTrue(pill.y() >= 0 && pill.bottom() <= h, ctx);
    }

    private static void assertPreviewBarValid(PaletteLayout layout, int w, String ctx) {
        PaletteLayout.Rect preview = layout.previewBar();
        assertFalse(preview.isEmpty(), ctx);
        assertTrue(preview.x() >= 0 && preview.right() <= w, ctx + " preview=" + preview);
        assertTrue(preview.width() <= PaletteLayout.MAX_PREVIEW_WIDTH, ctx + " previewW=" + preview.width());
        assertTrue(preview.y() > PaletteLayout.TITLE_BOTTOM_WITH_PREVIEW, ctx + " previewY=" + preview.y());
        assertTrue(layout.signSafeZone().y() - preview.bottom() >= PaletteLayout.MIN_PREVIEW_SIGN_GAP, ctx);
    }

    private static void assertDualPanelGeometry(
            PaletteLayout layout,
            int w,
            int h,
            boolean gradient,
            PaletteLayout.Rect bottomButton,
            String ctx
    ) {
        int centerX = w / 2;
        PaletteLayout.Rect left = layout.leftPanel();
        PaletteLayout.Rect right = layout.rightPanel();
        PaletteLayout.Rect preview = layout.previewBar();

        assertTrue(left.x() >= 0 && left.right() <= w && left.y() >= 0 && left.bottom() <= h, ctx + " left=" + left);
        assertTrue(right.x() >= 0 && right.right() <= w && right.y() >= 0 && right.bottom() <= h, ctx + " right=" + right);

        // Two-tier 2D avoidance contract
        boolean leftAboveDone = left.bottom() <= bottomButton.y() - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT;
        boolean rightAboveDone = right.bottom() <= bottomButton.y() - PaletteLayout.MIN_DONE_CLEARANCE_COMPACT;
        if (leftAboveDone) {
            assertTrue(left.right() <= centerX - PaletteLayout.SIGN_CLEAR_HALF_WIDTH,
                    ctx + " leftRight=" + left.right());
        } else {
            assertTrue(left.right() <= bottomButton.x() - PaletteLayout.BOTTOM_BUTTON_SIDE_GAP,
                    ctx + " leftRight=" + left.right());
        }
        if (rightAboveDone) {
            assertTrue(right.x() >= centerX + PaletteLayout.SIGN_CLEAR_HALF_WIDTH,
                    ctx + " rightLeft=" + right.x());
        } else {
            assertTrue(right.x() >= bottomButton.right() + PaletteLayout.BOTTOM_BUTTON_SIDE_GAP,
                    ctx + " rightLeft=" + right.x());
        }

        // Strict non-intersection with Done button, sign wood board, sign safe zone, and preview bar
        assertFalse(left.intersects(bottomButton), ctx);
        assertFalse(right.intersects(bottomButton), ctx);
        assertFalse(left.intersects(layout.signBoardRect()), ctx);
        assertFalse(right.intersects(layout.signBoardRect()), ctx);
        assertFalse(left.intersects(layout.signSafeZone()), ctx);
        assertFalse(right.intersects(layout.signSafeZone()), ctx);
        assertFalse(preview.intersects(left), ctx);
        assertFalse(preview.intersects(right), ctx);

        int requiredPreviewGap = layout.isCompact()
                ? PaletteLayout.MIN_PREVIEW_SIDE_GAP_COMPACT
                : PaletteLayout.MIN_PREVIEW_SIDE_GAP;
        assertTrue(preview.x() - left.right() >= requiredPreviewGap,
                ctx + " leftPreviewGap=" + (preview.x() - left.right()));
        assertTrue(right.x() - preview.right() >= requiredPreviewGap,
                ctx + " rightPreviewGap=" + (right.x() - preview.right()));

        // Child bounds inside parent panels (respecting scrollable viewport)
        assertTrue(layout.modeSwitch().x() >= left.x() && layout.modeSwitch().right() <= left.right(), ctx);
        assertTrue(layout.svBox().right() <= left.right(), ctx);
        assertTrue(layout.insertButton().right() <= left.right(), ctx);
        if (gradient) {
            assertTrue(layout.gradEndSlot().right() <= left.right(), ctx);
            assertTrue(layout.gradPreviewBar().bottom() < layout.hexInput().y(), ctx);
        }
        if (layout.leftMaxScroll() == 0) {
            assertTrue(layout.presetGrid().bottom() <= left.bottom(), ctx);
            if (layout.showRecentRow()) {
                assertTrue(layout.recentRow().bottom() <= left.bottom(), ctx);
            }
        } else {
            PaletteLayout scrolled = layout.withLeftScroll(layout.leftMaxScroll());
            int lastBottom = layout.showRecentRow() ? scrolled.recentRow().bottom() : scrolled.presetGrid().bottom();
            assertEquals(layout.leftViewport().bottom(), lastBottom, ctx);
        }

        assertTrue(layout.copyAllButton().right() <= right.right(), ctx);
        // Dual-panel mode places compact × collapse button in the top-right of the right panel (above style buttons)
        assertFalse(layout.collapseButton().isEmpty(), ctx);
        assertTrue(layout.collapseButton().x() >= right.x() && layout.collapseButton().right() <= right.right(), ctx);
        assertTrue(layout.collapseButton().y() >= layout.rightViewport().y(), ctx);
        assertTrue(layout.collapseButton().bottom() < layout.styleButtons()[0].y(), ctx);
        // Quick actions row 1: 文字居中 | 清除格式; row 2: full-width 格式记忆 glass toggle
        assertFalse(layout.centerTextButton().isEmpty(), ctx);
        assertFalse(layout.clearLineButton().isEmpty(), ctx);
        assertFalse(layout.formatMemoryButton().isEmpty(), ctx);
        assertFalse(layout.centerTextButton().intersects(layout.clearLineButton()), ctx);
        assertFalse(layout.centerTextButton().intersects(layout.formatMemoryButton()), ctx);
        assertFalse(layout.clearLineButton().intersects(layout.formatMemoryButton()), ctx);
        assertEquals(layout.centerTextButton().x(), layout.formatMemoryButton().x(), ctx);
        assertEquals(layout.clearLineButton().right(), layout.formatMemoryButton().right(), ctx);
        assertTrue(layout.formatMemoryButton().y() > layout.centerTextButton().bottom(), ctx);
        assertTrue(layout.centerTextButton().x() >= right.x(), ctx);
        assertTrue(layout.clearLineButton().right() <= right.right(), ctx);
        if (layout.rightMaxScroll() == 0) {
            assertTrue(layout.formatMemoryButton().bottom() <= right.bottom(), ctx);
        } else {
            PaletteLayout scrolled = layout.withRightScroll(layout.rightMaxScroll());
            assertEquals(layout.rightViewport().bottom(), scrolled.formatMemoryButton().bottom(), ctx);
        }
    }

    private static void assertUnifiedPanelGeometry(
            PaletteLayout layout,
            int w,
            int h,
            boolean gradient,
            PaletteLayout.Rect bottomButton,
            String ctx
    ) {
        PaletteLayout.Rect panel = layout.unifiedPanel();
        PaletteLayout.Rect preview = layout.previewBar();

        assertFalse(panel.isEmpty(), ctx);
        assertTrue(panel.x() >= 0 && panel.right() <= w && panel.y() >= 0 && panel.bottom() <= h, ctx + " panel=" + panel);
        assertFalse(panel.intersects(bottomButton), ctx);
        assertFalse(panel.intersects(layout.signBoardRect()), ctx);
        assertFalse(panel.intersects(layout.signSafeZone()), ctx);
        assertFalse(panel.intersects(preview), ctx);
        assertTrue(panel.x() - preview.right() >= PaletteLayout.MIN_PREVIEW_SIDE_GAP_COMPACT,
                ctx + " previewGap=" + (panel.x() - preview.right()));

        // Sticky unified header controls remain inside panel
        assertTrue(layout.unifiedTabSwitch().x() >= panel.x(), ctx);
        assertTrue(layout.unifiedCollapseButton().right() <= panel.right(), ctx);
        assertTrue(layout.unifiedPaletteTab().bottom() < layout.unifiedDividerY(), ctx);

        // Both tab bodies stay horizontally inside panel & scrollable to bottom
        assertTrue(layout.modeSwitch().right() <= panel.right(), ctx);
        assertTrue(layout.svBox().right() <= panel.right(), ctx);
        assertTrue(layout.hexInput().right() <= panel.right(), ctx);
        assertTrue(layout.insertButton().right() <= panel.right(), ctx);
        if (gradient) {
            assertTrue(layout.gradEndSlot().right() <= panel.right(), ctx);
        }
        PaletteLayout scrolledLeft = layout.withLeftScroll(layout.leftMaxScroll());
        int leftBottom = layout.showRecentRow() ? scrolledLeft.recentRow().bottom() : scrolledLeft.presetGrid().bottom();
        assertTrue(leftBottom <= layout.leftViewport().bottom(), ctx);

        assertTrue(layout.copyAllButton().right() <= panel.right(), ctx);
        // Unified mode reuses sticky unifiedCollapseButton and omits duplicate collapse icon inside the body
        assertTrue(layout.collapseButton().isEmpty(), ctx);
        assertFalse(layout.centerTextButton().isEmpty(), ctx);
        assertFalse(layout.clearLineButton().isEmpty(), ctx);
        assertFalse(layout.formatMemoryButton().isEmpty(), ctx);
        assertFalse(layout.centerTextButton().intersects(layout.clearLineButton()), ctx);
        assertFalse(layout.centerTextButton().intersects(layout.formatMemoryButton()), ctx);
        assertEquals(layout.centerTextButton().x(), layout.formatMemoryButton().x(), ctx);
        assertEquals(layout.clearLineButton().right(), layout.formatMemoryButton().right(), ctx);
        assertTrue(layout.clearLineButton().right() <= panel.right(), ctx);
        PaletteLayout scrolledRight = layout.withRightScroll(layout.rightMaxScroll());
        assertTrue(scrolledRight.formatMemoryButton().bottom() <= layout.rightViewport().bottom(), ctx);
    }
}
