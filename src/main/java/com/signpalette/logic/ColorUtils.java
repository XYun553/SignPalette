package com.signpalette.logic;

import java.util.Locale;
import java.util.Optional;

/**
 * Pure Java HSV/RGB/Hex color conversion, validation, and ARGB interpolation helpers.
 */
public final class ColorUtils {

    private static final char[] HEX_LOWER = "0123456789abcdef".toCharArray();
    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();

    private ColorUtils() {
    }

    /**
     * HSV color representation: hue in [0, 360), saturation in [0, 1], value in [0, 1].
     */
    public record HsvColor(float h, float s, float v) {
    }

    /**
     * Clamps a float value into [min, max].
     */
    public static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Clamps a double value into [min, max].
     */
    public static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Wraps a hue angle in degrees into [0, 360).
     */
    public static float normalizeHue(float hue) {
        if (Float.isNaN(hue) || Float.isInfinite(hue)) {
            return 0.0f;
        }
        float wrapped = hue % 360.0f;
        if (wrapped < 0.0f) {
            wrapped += 360.0f;
        }
        return wrapped >= 360.0f ? 0.0f : wrapped;
    }

    /**
     * Converts HSV to packed 24-bit RGB ({@code 0x00RRGGBB}).
     */
    public static int hsvToRgb(float hue, float saturation, float value) {
        float h = normalizeHue(hue);
        float s = clamp(saturation, 0.0f, 1.0f);
        float v = clamp(value, 0.0f, 1.0f);

        float c = v * s;
        float sector = h / 60.0f;
        float x = c * (1.0f - Math.abs((sector % 2.0f) - 1.0f));
        float m = v - c;

        float r1;
        float g1;
        float b1;
        if (sector < 1.0f) {
            r1 = c;
            g1 = x;
            b1 = 0.0f;
        } else if (sector < 2.0f) {
            r1 = x;
            g1 = c;
            b1 = 0.0f;
        } else if (sector < 3.0f) {
            r1 = 0.0f;
            g1 = c;
            b1 = x;
        } else if (sector < 4.0f) {
            r1 = 0.0f;
            g1 = x;
            b1 = c;
        } else if (sector < 5.0f) {
            r1 = x;
            g1 = 0.0f;
            b1 = c;
        } else {
            r1 = c;
            g1 = 0.0f;
            b1 = x;
        }

        int r = Math.min(255, Math.max(0, Math.round((r1 + m) * 255.0f)));
        int g = Math.min(255, Math.max(0, Math.round((g1 + m) * 255.0f)));
        int b = Math.min(255, Math.max(0, Math.round((b1 + m) * 255.0f)));
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Converts HSV to packed 32-bit ARGB ({@code 0xAARRGGBB}).
     */
    public static int hsvToArgb(float hue, float saturation, float value, int alpha) {
        return withAlpha(hsvToRgb(hue, saturation, value), alpha);
    }

    /**
     * Converts packed 24-bit (or 32-bit, alpha ignored) RGB into HSV.
     */
    public static HsvColor rgbToHsv(int rgb) {
        return rgbToHsv(rgb, 0.0f);
    }

    /**
     * Converts packed RGB into HSV, preserving {@code fallbackHue} when the color is achromatic.
     */
    public static HsvColor rgbToHsv(int rgb, float fallbackHue) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;

        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;

        float h;
        if (delta < 1e-6f) {
            h = normalizeHue(fallbackHue);
        } else if (max == r) {
            h = normalizeHue(60.0f * (((g - b) / delta) % 6.0f));
        } else if (max == g) {
            h = normalizeHue(60.0f * (((b - r) / delta) + 2.0f));
        } else {
            h = normalizeHue(60.0f * (((r - g) / delta) + 4.0f));
        }

        float s = max < 1e-6f ? 0.0f : (delta / max);
        return new HsvColor(h, clamp(s, 0.0f, 1.0f), clamp(max, 0.0f, 1.0f));
    }

    /**
     * Formats packed RGB as a 6-character hex string (without prefix) using a fast lookup table
     * (zero {@code String.format} / {@code Formatter} overhead).
     */
    public static String rgbToHex(int rgb, boolean uppercase) {
        char[] table = uppercase ? HEX_UPPER : HEX_LOWER;
        char[] out = new char[6];
        out[0] = table[(rgb >>> 20) & 0xF];
        out[1] = table[(rgb >>> 16) & 0xF];
        out[2] = table[(rgb >>> 12) & 0xF];
        out[3] = table[(rgb >>> 8) & 0xF];
        out[4] = table[(rgb >>> 4) & 0xF];
        out[5] = table[rgb & 0xF];
        return new String(out);
    }

    /**
     * Parses 6 ASCII hexadecimal digits starting at {@code offset} inside {@code s} without allocating a substring.
     */
    public static int parseHex6At(CharSequence s, int offset) {
        int val = 0;
        for (int i = 0; i < 6; i++) {
            char c = s.charAt(offset + i);
            int digit;
            if (c >= '0' && c <= '9') {
                digit = c - '0';
            } else if (c >= 'a' && c <= 'f') {
                digit = c - 'a' + 10;
            } else if (c >= 'A' && c <= 'F') {
                digit = c - 'A' + 10;
            } else {
                throw new IllegalArgumentException("Invalid hex digit '" + c + "' at index " + (offset + i));
            }
            val = (val << 4) | digit;
        }
        return val;
    }

    /**
     * Formats a valid 6-character hex string as {@code &#rrggbb} or {@code &#RRGGBB}.
     */
    public static String formatColorCode(String rawHex, boolean uppercase) {
        String normalized = normalizeHex(rawHex, uppercase)
                .orElseThrow(() -> new IllegalArgumentException("Invalid hex color: " + rawHex));
        return "&#" + normalized;
    }

    /**
     * Returns true iff {@code hex} consists of exactly 6 ASCII hexadecimal digits.
     */
    public static boolean isValidHex6(String hex) {
        if (hex == null || hex.length() != 6) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            if (!isHexDigit(hex.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns true iff {@code c} is an ASCII hexadecimal digit ({@code 0-9}, {@code a-f}, {@code A-F}).
     */
    public static boolean isHexDigit(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
    }

    /**
     * Normalizes a user-supplied hex string (accepting optional leading {@code &#}, {@code #}, or {@code 0x})
     * into a lowercase 6-digit hex string.
     */
    public static Optional<String> normalizeHex(String raw) {
        return normalizeHex(raw, false);
    }

    /**
     * Normalizes a user-supplied hex string (accepting optional leading {@code &#}, {@code #}, or {@code 0x})
     * into a 6-digit hex string in the requested case.
     */
    public static Optional<String> normalizeHex(String raw, boolean uppercase) {
        if (raw == null) {
            return Optional.empty();
        }
        String s = raw.trim();
        if (s.startsWith("&#")) {
            s = s.substring(2);
        } else if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        if (!isValidHex6(s)) {
            return Optional.empty();
        }
        return Optional.of(uppercase ? s.toUpperCase(Locale.ROOT) : s.toLowerCase(Locale.ROOT));
    }

    /**
     * Extracts up to 6 ASCII hex characters from raw input/paste text (ignoring leading prefixes and invalid chars).
     */
    public static String sanitizeHexInput(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("&#")) {
            s = s.substring(2);
        } else if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        StringBuilder out = new StringBuilder(6);
        for (int i = 0; i < s.length() && out.length() < 6; i++) {
            char c = s.charAt(i);
            if (isHexDigit(c)) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Parses a valid hex string (optional {@code &#} / {@code #} / {@code 0x}) to {@code 0x00RRGGBB}.
     */
    public static int hexToRgb(String rawHex) {
        String normalized = normalizeHex(rawHex)
                .orElseThrow(() -> new IllegalArgumentException("Invalid hex color: " + rawHex));
        return Integer.parseInt(normalized, 16);
    }

    /**
     * Combines 24-bit RGB and 8-bit alpha [0, 255] into {@code 0xAARRGGBB}.
     */
    public static int withAlpha(int rgb, int alpha) {
        int a = Math.min(255, Math.max(0, alpha));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    /**
     * Linearly interpolates between two ARGB colors.
     */
    public static int lerpArgb(int from, int to, float t) {
        float k = clamp(t, 0.0f, 1.0f);
        int fa = (from >>> 24) & 0xFF;
        int fr = (from >>> 16) & 0xFF;
        int fg = (from >>> 8) & 0xFF;
        int fb = from & 0xFF;

        int ta = (to >>> 24) & 0xFF;
        int tr = (to >>> 16) & 0xFF;
        int tg = (to >>> 8) & 0xFF;
        int tb = to & 0xFF;

        int a = Math.round(fa + (ta - fa) * k);
        int r = Math.round(fr + (tr - fr) * k);
        int g = Math.round(fg + (tg - fg) * k);
        int b = Math.round(fb + (tb - fb) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Computes sRGB approximate relative luminance in [0, 1].
     */
    public static double relativeLuminance(int rgb) {
        double r = ((rgb >> 16) & 0xFF) / 255.0;
        double g = ((rgb >> 8) & 0xFF) / 255.0;
        double b = (rgb & 0xFF) / 255.0;
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
}
