package com.signpalette.logic;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ColorUtilsTest {

    @Test
    void hsvToRgbPrimaryAndEdgeColors() {
        assertEquals(0xFF0000, ColorUtils.hsvToRgb(0f, 1f, 1f));
        assertEquals(0xFFFF00, ColorUtils.hsvToRgb(60f, 1f, 1f));
        assertEquals(0x00FF00, ColorUtils.hsvToRgb(120f, 1f, 1f));
        assertEquals(0x00FFFF, ColorUtils.hsvToRgb(180f, 1f, 1f));
        assertEquals(0x0000FF, ColorUtils.hsvToRgb(240f, 1f, 1f));
        assertEquals(0xFF00FF, ColorUtils.hsvToRgb(300f, 1f, 1f));
        assertEquals(0xFF0000, ColorUtils.hsvToRgb(360f, 1f, 1f));
        assertEquals(0xFF0000, ColorUtils.hsvToRgb(-360f, 1f, 1f));
        assertEquals(0xFFFFFF, ColorUtils.hsvToRgb(180f, 0f, 1f));
        assertEquals(0x000000, ColorUtils.hsvToRgb(180f, 1f, 0f));
    }

    @Test
    void hsvRgbRoundTrip() {
        int[] samples = {0xeeaa6b, 0xff6b6b, 0x54a0ff, 0x2ecc71, 0x9b59b6, 0x1c1c1e, 0xffffff, 0x000000, 0x57606f};
        for (int rgb : samples) {
            ColorUtils.HsvColor hsv = ColorUtils.rgbToHsv(rgb);
            int converted = ColorUtils.hsvToRgb(hsv.h(), hsv.s(), hsv.v());
            assertEquals(rgb, converted, () -> "Mismatch for #" + ColorUtils.rgbToHex(rgb, false));
        }
    }

    @Test
    void rgbToHsvPreservesFallbackHueOnGrayscale() {
        ColorUtils.HsvColor white = ColorUtils.rgbToHsv(0xFFFFFF, 215.0f);
        assertEquals(215.0f, white.h(), 0.001f);
        assertEquals(0.0f, white.s(), 0.001f);
        assertEquals(1.0f, white.v(), 0.001f);

        ColorUtils.HsvColor black = ColorUtils.rgbToHsv(0x000000, 42.5f);
        assertEquals(42.5f, black.h(), 0.001f);
        assertEquals(0.0f, black.v(), 0.001f);
    }

    @Test
    void normalizeHexHandlesPrefixesCaseAndInvalidValues() {
        assertEquals(Optional.of("eeaa6b"), ColorUtils.normalizeHex("eeaa6b"));
        assertEquals(Optional.of("eeaa6b"), ColorUtils.normalizeHex("EEAA6B"));
        assertEquals(Optional.of("eeaa6b"), ColorUtils.normalizeHex("#EeAa6B"));
        assertEquals(Optional.of("eeaa6b"), ColorUtils.normalizeHex("&#eeaa6b"));
        assertEquals(Optional.of("eeaa6b"), ColorUtils.normalizeHex("  &#EEAA6B  "));
        assertEquals(Optional.of("eeaa6b"), ColorUtils.normalizeHex("0xeeaa6b"));
        assertEquals(Optional.of("EEAA6B"), ColorUtils.normalizeHex("&#eeaa6b", true));

        assertTrue(ColorUtils.normalizeHex(null).isEmpty());
        assertTrue(ColorUtils.normalizeHex("").isEmpty());
        assertTrue(ColorUtils.normalizeHex("#fff").isEmpty());
        assertTrue(ColorUtils.normalizeHex("eeaa6").isEmpty());
        assertTrue(ColorUtils.normalizeHex("eeaa6b7").isEmpty());
        assertTrue(ColorUtils.normalizeHex("zzzzzz").isEmpty());
    }

    @Test
    void sanitizeHexInputExtractsHexCharsUpToSix() {
        assertEquals("eeaa6b", ColorUtils.sanitizeHexInput("&#eeaa6b"));
        assertEquals("FF6B6B", ColorUtils.sanitizeHexInput("  #FF6B6B99 "));
        assertEquals("a1b2c3", ColorUtils.sanitizeHexInput("a1-b2_c3!"));
        assertEquals("", ColorUtils.sanitizeHexInput(null));
    }

    @Test
    void formatColorCodeAndLerp() {
        assertEquals("&#eeaa6b", ColorUtils.formatColorCode("#EEAA6B", false));
        assertEquals("&#EEAA6B", ColorUtils.formatColorCode("eeaa6b", true));
        assertThrows(IllegalArgumentException.class, () -> ColorUtils.formatColorCode("xyz", false));

        assertEquals(0x80123456, ColorUtils.withAlpha(0xFF123456, 0x80));
        assertEquals(0xFF000000, ColorUtils.lerpArgb(0xFF000000, 0xFFFFFFFF, 0.0f));
        assertEquals(0xFFFFFFFF, ColorUtils.lerpArgb(0xFF000000, 0xFFFFFFFF, 1.0f));
        assertEquals(0xFF808080, ColorUtils.lerpArgb(0xFF000000, 0xFFFFFFFF, 0.5f));
    }
}
