package com.signpalette.ui.render;

import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.GradientEngine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaletteTextureCacheLogicTest {

    @Test
    void nineSliceDimensionsStayTinyAndSeamlessAcrossLinearEdges() {
        assertEquals(2, PaletteTextureMath.snapRadius(1));
        assertEquals(2, PaletteTextureMath.snapRadius(2));
        assertEquals(2, PaletteTextureMath.snapRadius(3));
        assertEquals(4, PaletteTextureMath.snapRadius(4));
        assertEquals(6, PaletteTextureMath.snapRadius(5));
        assertEquals(6, PaletteTextureMath.snapRadius(6));
        assertEquals(6, PaletteTextureMath.snapRadius(7));
        assertEquals(10, PaletteTextureMath.snapRadius(9));
        assertEquals(10, PaletteTextureMath.snapRadius(10));

        assertEquals(23, PaletteTextureMath.nineSliceTexSize(10));
        assertTrue(23 * 23 < 600, "r=10 9-slice mask must remain under 600 pixels");

        int totalPixels = 0;
        for (int r : PaletteTextureMath.PREBAKED_RADII) {
            int size = PaletteTextureMath.nineSliceTexSize(r);
            assertEquals(2 * r + 3, size);
            int[] fill = new int[size * size];
            int[] border = new int[size * size];
            PaletteTextureMath.fillNineSliceSolid(fill, r);
            PaletteTextureMath.fillNineSliceBorder(border, r);
            totalPixels += size * size * 2;

            // Pure white RGB everywhere (alpha carries AA coverage for GPU tinting)
            for (int px : fill) {
                assertEquals(0x00FFFFFF, px & 0x00FFFFFF);
            }
            for (int px : border) {
                assertEquals(0x00FFFFFF, px & 0x00FFFFFF);
            }

            // Extreme outer corner transparent for rounded shapes
            if (r >= 4) {
                assertEquals(0, (fill[0] >>> 24) & 0xFF);
            }
            // Center pixel opaque for fill, transparent for border
            int mid = r + 1;
            assertEquals(255, (fill[mid * size + mid] >>> 24) & 0xFF);
            assertEquals(0, (border[mid * size + mid] >>> 24) & 0xFF);

            // Flat middle columns [r, r+1, r+2] must be identical along every row so LINEAR stretch has zero seam
            for (int y = 0; y < size; y++) {
                int row = y * size;
                assertEquals(fill[row + r], fill[row + r + 1], "fill seam at r=" + r + " y=" + y);
                assertEquals(fill[row + r + 1], fill[row + r + 2], "fill seam at r=" + r + " y=" + y);
                assertEquals(border[row + r], border[row + r + 1], "border seam at r=" + r + " y=" + y);
                assertEquals(border[row + r + 1], border[row + r + 2], "border seam at r=" + r + " y=" + y);
            }
            // Top flat edge of border is full alpha, second row is transparent (clean 1px hairline)
            assertEquals(255, (border[mid] >>> 24) & 0xFF);
            assertEquals(0, (border[size + mid] >>> 24) & 0xFF);
        }

        // Shadow mask interior transparent so translucent glass panels keep clean clarity
        int sSize = PaletteTextureMath.SHADOW_TEX_SIZE;
        int[] shadow = new int[sSize * sSize];
        PaletteTextureMath.fillPanelShadowMask(shadow);
        assertEquals(0, (shadow[(sSize / 2) * sSize + (sSize / 2)] >>> 24) & 0xFF);
        assertEquals(0, (shadow[0] >>> 24) & 0xFF);

        int grandTotalPixels = totalPixels
                + sSize * sSize
                + PaletteTextureMath.HAIRLINE_TEX_WIDTH
                + (PaletteTextureMath.CURSOR_LOGICAL_SIZE * PaletteTextureMath.CURSOR_SUPERSAMPLE)
                * (PaletteTextureMath.CURSOR_LOGICAL_SIZE * PaletteTextureMath.CURSOR_SUPERSAMPLE) * 2
                + (PaletteTextureMath.THUMB_LOGICAL_W * PaletteTextureMath.THUMB_SUPERSAMPLE)
                * (PaletteTextureMath.THUMB_LOGICAL_H * PaletteTextureMath.THUMB_SUPERSAMPLE) * 2
                + PaletteTextureMath.HUE_TEX_WIDTH
                + PaletteTextureMath.GRADIENT_TEX_WIDTH
                + PaletteTextureMath.SV_TEX_SIZE * PaletteTextureMath.SV_TEX_SIZE;
        assertTrue(grandTotalPixels < 10_000, "Total VRAM footprint should be tiny (<10k px), was " + grandTotalPixels);
    }

    @Test
    void hueStripIsGeneratedStrictlyOnce() {
        assertEquals(128, PaletteTextureMath.HUE_TEX_WIDTH);
        assertEquals(1, PaletteTextureMath.HUE_TEX_HEIGHT);

        int[] buf = new int[PaletteTextureMath.HUE_TEX_WIDTH];
        PaletteTextureMath.HueCacheState state = new PaletteTextureMath.HueCacheState();

        assertTrue(state.ensureGenerated(buf));
        assertEquals(1, state.getUpdateCount());
        assertEquals(0xFFFF0000, buf[0]);
        assertEquals(0xFFFF0000, buf[buf.length - 1]);

        // Repeated calls (including simulating reopening sign 50 times) never regenerate
        for (int i = 0; i < 50; i++) {
            assertFalse(state.ensureGenerated(buf));
        }
        assertEquals(1, state.getUpdateCount());
    }

    @Test
    void svCacheSkipsRegenerationForSameHueTinyDeltaAndSvDrag() {
        assertEquals(64, PaletteTextureMath.SV_TEX_SIZE);

        int size = PaletteTextureMath.SV_TEX_SIZE;
        int[] buf = new int[size * size];
        PaletteTextureMath.SvCacheState state = new PaletteTextureMath.SvCacheState();

        assertTrue(state.updateIfNeeded(210.0f, buf));
        assertEquals(1, state.getUpdateCount());

        // Exact corners: top-left white, top-right pure hue(210), bottom row black
        assertEquals(0xFFFFFFFF, buf[0]);
        assertEquals(0xFF000000 | ColorUtils.hsvToRgb(210.0f, 1.0f, 1.0f), buf[size - 1]);
        assertEquals(0xFF000000, buf[(size - 1) * size]);
        assertEquals(0xFF000000, buf[(size - 1) * size + (size - 1)]);

        // Interior sample matches ColorUtils.hsvToRgb within +-1 LSB
        int sx = 37;
        int sy = 19;
        int actual = buf[sy * size + sx] & 0x00FFFFFF;
        int expected = ColorUtils.hsvToRgb(210.0f, sx / (float) (size - 1), 1.0f - sy / (float) (size - 1));
        assertTrue(Math.abs(((actual >> 16) & 0xFF) - ((expected >> 16) & 0xFF)) <= 1);
        assertTrue(Math.abs(((actual >> 8) & 0xFF) - ((expected >> 8) & 0xFF)) <= 1);
        assertTrue(Math.abs((actual & 0xFF) - (expected & 0xFF)) <= 1);

        // Simulate 500 frames / SV drags with unchanged hue -> zero pixel regenerations
        for (int i = 0; i < 500; i++) {
            assertFalse(state.updateIfNeeded(210.0f, buf));
        }
        // Within epsilon (0.001f) -> skipped
        assertFalse(state.updateIfNeeded(210.0008f, buf));
        assertFalse(state.updateIfNeeded(209.9993f, buf));
        assertEquals(1, state.getUpdateCount());

        // Beyond epsilon -> regenerates once
        assertTrue(state.updateIfNeeded(210.005f, buf));
        assertEquals(2, state.getUpdateCount());

        // Circular wrap-around near 0° / 360° stays within epsilon
        assertTrue(state.updateIfNeeded(359.9996f, buf));
        assertEquals(3, state.getUpdateCount());
        assertFalse(state.updateIfNeeded(0.0002f, buf));
        assertEquals(3, state.getUpdateCount());
    }

    @Test
    void gradientCacheUpdatesOnlyWhenEndpointsChange() {
        assertEquals(64, PaletteTextureMath.GRADIENT_TEX_WIDTH);
        assertEquals(1, PaletteTextureMath.GRADIENT_TEX_HEIGHT);

        int[] buf = new int[PaletteTextureMath.GRADIENT_TEX_WIDTH];
        PaletteTextureMath.GradientCacheState state = new PaletteTextureMath.GradientCacheState();

        assertTrue(state.updateIfNeeded(0xFF6B6B, 0x4ECDC4, buf));
        assertEquals(1, state.getUpdateCount());
        assertEquals(0xFFFF6B6B, buf[0]);
        assertEquals(0xFF4ECDC4, buf[buf.length - 1]);

        int midIdx = 31;
        int expectedMid = GradientEngine.interpolateRgb(0xFF6B6B, 0x4ECDC4, midIdx / 63.0);
        int actualMid = buf[midIdx] & 0x00FFFFFF;
        assertTrue(Math.abs(((actualMid >> 16) & 0xFF) - ((expectedMid >> 16) & 0xFF)) <= 1);
        assertTrue(Math.abs(((actualMid >> 8) & 0xFF) - ((expectedMid >> 8) & 0xFF)) <= 1);
        assertTrue(Math.abs((actualMid & 0xFF) - (expectedMid & 0xFF)) <= 1);

        // Same endpoints (even with different upper alpha bits) must not regenerate
        assertFalse(state.updateIfNeeded(0xFF6B6B, 0x4ECDC4, buf));
        assertFalse(state.updateIfNeeded(0xAAFF6B6B, 0x114ECDC4, buf));
        assertEquals(1, state.getUpdateCount());

        // Changing start color regenerates
        assertTrue(state.updateIfNeeded(0x112233, 0x4ECDC4, buf));
        assertEquals(2, state.getUpdateCount());
        assertEquals(0xFF112233, buf[0]);

        // Swapping endpoints regenerates
        assertTrue(state.updateIfNeeded(0x4ECDC4, 0x112233, buf));
        assertEquals(3, state.getUpdateCount());
        assertEquals(0xFF4ECDC4, buf[0]);
        assertEquals(0xFF112233, buf[buf.length - 1]);
    }

    @Test
    void fullProceduralPixelGenerationCompletesRapidly() {
        int[] maskBuf = new int[23 * 23];
        int[] shadowBuf = new int[PaletteTextureMath.SHADOW_TEX_SIZE * PaletteTextureMath.SHADOW_TEX_SIZE];
        int[] hairlineBuf = new int[PaletteTextureMath.HAIRLINE_TEX_WIDTH];
        int cursorPx = PaletteTextureMath.CURSOR_LOGICAL_SIZE * PaletteTextureMath.CURSOR_SUPERSAMPLE;
        int[] ringBuf = new int[cursorPx * cursorPx];
        int[] dotBuf = new int[cursorPx * cursorPx];
        int thumbPx = PaletteTextureMath.THUMB_LOGICAL_W * PaletteTextureMath.THUMB_SUPERSAMPLE
                * PaletteTextureMath.THUMB_LOGICAL_H * PaletteTextureMath.THUMB_SUPERSAMPLE;
        int[] frameBuf = new int[thumbPx];
        int[] fillBuf = new int[thumbPx];
        int[] hueBuf = new int[PaletteTextureMath.HUE_TEX_WIDTH];
        int[] gradBuf = new int[PaletteTextureMath.GRADIENT_TEX_WIDTH];
        int[] svBuf = new int[PaletteTextureMath.SV_TEX_SIZE * PaletteTextureMath.SV_TEX_SIZE];

        // Warm-up passes to measure steady JIT generation speed
        for (int w = 0; w < 5; w++) {
            generateAll(maskBuf, shadowBuf, hairlineBuf, ringBuf, dotBuf, frameBuf, fillBuf, hueBuf, gradBuf, svBuf);
        }

        long start = System.nanoTime();
        generateAll(maskBuf, shadowBuf, hairlineBuf, ringBuf, dotBuf, frameBuf, fillBuf, hueBuf, gradBuf, svBuf);
        double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
        assertTrue(elapsedMs < 3.0, "Full procedural pixel generation should be < 3ms, measured " + elapsedMs + " ms");
    }

    private static void generateAll(
            int[] maskBuf,
            int[] shadowBuf,
            int[] hairlineBuf,
            int[] ringBuf,
            int[] dotBuf,
            int[] frameBuf,
            int[] fillBuf,
            int[] hueBuf,
            int[] gradBuf,
            int[] svBuf
    ) {
        for (int r : PaletteTextureMath.PREBAKED_RADII) {
            PaletteTextureMath.fillNineSliceSolid(maskBuf, r);
            PaletteTextureMath.fillNineSliceBorder(maskBuf, r);
        }
        PaletteTextureMath.fillPanelShadowMask(shadowBuf);
        PaletteTextureMath.fillTaperedHairline(hairlineBuf, hairlineBuf.length);
        PaletteTextureMath.fillPickerCursor(ringBuf, dotBuf);
        PaletteTextureMath.fillHueThumb(frameBuf, fillBuf);
        PaletteTextureMath.fillHueStrip(hueBuf, hueBuf.length);
        PaletteTextureMath.fillGradientStrip(gradBuf, gradBuf.length, 0xFF6B6B, 0x4ECDC4);
        PaletteTextureMath.fillSvGrid(svBuf, PaletteTextureMath.SV_TEX_SIZE, PaletteTextureMath.SV_TEX_SIZE, 32.0f);
    }
}
