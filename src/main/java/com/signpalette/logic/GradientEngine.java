package com.signpalette.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java linear RGB gradient generator for Minecraft sign lines using {@code &#rrggbb} codes.
 * Correctly handles multi-byte Unicode / CJK characters via {@link String#codePoints()},
 * preserves per-character active formatting codes ({@code &l, &o, &n, &m, &k}),
 * skips color codes on whitespace when neither underline ({@code &n}) nor strikethrough ({@code &m}) is active,
 * and enforces {@link FormatCodeEngine#MAX_RAW_LINE_LENGTH}.
 */
public final class GradientEngine {

    public static final String DEFAULT_START_HEX = "ff6b6b";
    public static final String DEFAULT_END_HEX = "4ecdc4";

    private GradientEngine() {
    }

    public enum Status {
        SUCCESS,
        EMPTY_TEXT,
        EXCEEDS_MAX_LENGTH
    }

    /**
     * Immutable outcome of applying a linear color gradient.
     */
    public record GradientResult(Status status, String text, int cursorPos, boolean changed) {
        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }
    }

    private record StyledCodePoint(
            int codePoint,
            boolean bold,
            boolean italic,
            boolean underlined,
            boolean strikethrough,
            boolean obfuscated
    ) {
        boolean shouldSkipColorCode() {
            return Character.isWhitespace(codePoint) && !underlined && !strikethrough;
        }

        void appendStyleCodes(StringBuilder sb) {
            if (bold) {
                sb.append("&l");
            }
            if (italic) {
                sb.append("&o");
            }
            if (underlined) {
                sb.append("&n");
            }
            if (strikethrough) {
                sb.append("&m");
            }
            if (obfuscated) {
                sb.append("&k");
            }
        }
    }

    private static final class StyleState {
        boolean bold;
        boolean italic;
        boolean underlined;
        boolean strikethrough;
        boolean obfuscated;

        void reset() {
            bold = false;
            italic = false;
            underlined = false;
            strikethrough = false;
            obfuscated = false;
        }

        void applyStyleChar(char c) {
            switch (Character.toLowerCase(c)) {
                case 'l' -> bold = true;
                case 'o' -> italic = true;
                case 'n' -> underlined = true;
                case 'm' -> strikethrough = true;
                case 'k' -> obfuscated = true;
                default -> {
                }
            }
        }
    }

    /**
     * Convenience overload applying a gradient across the entire line.
     */
    public static GradientResult applyGradient(String line, String startHex, String endHex, boolean uppercaseHex) {
        String safe = line == null ? "" : line;
        return applyGradient(safe, safe.length(), safe.length(), startHex, endHex, uppercaseHex);
    }

    /**
     * Applies a linear RGB gradient from {@code startHex} to {@code endHex} on the selected range
     * (when {@code cursorPos != selectionPos}) or the entire line otherwise.
     */
    public static GradientResult applyGradient(
            String line,
            int cursorPos,
            int selectionPos,
            String startHex,
            String endHex,
            boolean uppercaseHex
    ) {
        int startRgb = ColorUtils.hexToRgb(startHex);
        int endRgb = ColorUtils.hexToRgb(endHex);

        String safeLine = line == null ? "" : line;
        int len = safeLine.length();
        int clampedCursor = Math.max(0, Math.min(len, cursorPos));
        int clampedSelection = Math.max(0, Math.min(len, selectionPos));

        boolean hasSelection = clampedCursor != clampedSelection;
        int rangeStart = hasSelection ? Math.min(clampedCursor, clampedSelection) : 0;
        int rangeEnd = hasSelection ? Math.max(clampedCursor, clampedSelection) : len;

        String prefix = safeLine.substring(0, rangeStart);
        String target = safeLine.substring(rangeStart, rangeEnd);
        String suffix = safeLine.substring(rangeEnd);

        // Compute styles already active entering the selected range
        StyleState state = new StyleState();
        if (hasSelection && !prefix.isEmpty()) {
            advanceStyleState(prefix, state);
        }

        List<StyledCodePoint> chars = extractStyledCodePoints(target, state);
        int coloredCount = 0;
        for (StyledCodePoint scp : chars) {
            if (!scp.shouldSkipColorCode()) {
                coloredCount++;
            }
        }
        if (chars.isEmpty() || coloredCount == 0) {
            return new GradientResult(Status.EMPTY_TEXT, safeLine, clampedCursor, false);
        }

        int sr = (startRgb >> 16) & 0xFF;
        int sg = (startRgb >> 8) & 0xFF;
        int sb = startRgb & 0xFF;
        int er = (endRgb >> 16) & 0xFF;
        int eg = (endRgb >> 8) & 0xFF;
        int eb = endRgb & 0xFF;

        StringBuilder segment = new StringBuilder(chars.size() * 12);
        int coloredIndex = 0;
        for (StyledCodePoint scp : chars) {
            if (scp.shouldSkipColorCode()) {
                segment.appendCodePoint(scp.codePoint());
                continue;
            }
            double t = coloredCount == 1 ? 0.0 : (double) coloredIndex / (double) (coloredCount - 1);
            int r = clampByte(Math.round(sr + (er - sr) * t));
            int g = clampByte(Math.round(sg + (eg - sg) * t));
            int b = clampByte(Math.round(sb + (eb - sb) * t));
            int rgb = (r << 16) | (g << 8) | b;

            segment.append("&#").append(ColorUtils.rgbToHex(rgb, uppercaseHex));
            scp.appendStyleCodes(segment);
            segment.appendCodePoint(scp.codePoint());
            coloredIndex++;
        }

        String generated = segment.toString();
        String result = prefix + generated + suffix;
        if (result.length() > FormatCodeEngine.MAX_RAW_LINE_LENGTH) {
            return new GradientResult(Status.EXCEEDS_MAX_LENGTH, safeLine, clampedCursor, false);
        }

        int newCursor = prefix.length() + generated.length();
        return new GradientResult(Status.SUCCESS, result, newCursor, !result.equals(safeLine));
    }

    /**
     * Interpolates two 24-bit RGB colors linearly at {@code t} in {@code [0, 1]}.
     */
    public static int interpolateRgb(int startRgb, int endRgb, double t) {
        double k = ColorUtils.clamp(t, 0.0, 1.0);
        int sr = (startRgb >> 16) & 0xFF;
        int sg = (startRgb >> 8) & 0xFF;
        int sb = startRgb & 0xFF;
        int er = (endRgb >> 16) & 0xFF;
        int eg = (endRgb >> 8) & 0xFF;
        int eb = endRgb & 0xFF;

        int r = clampByte(Math.round(sr + (er - sr) * k));
        int g = clampByte(Math.round(sg + (eg - sg) * k));
        int b = clampByte(Math.round(sb + (eb - sb) * k));
        return (r << 16) | (g << 8) | b;
    }

    private static void advanceStyleState(String text, StyleState state) {
        int i = 0;
        int len = text.length();
        while (i < len) {
            if (SignTextParser.isHexCodeAt(text, i)) {
                state.reset();
                i += 8;
            } else if (SignTextParser.isLegacyColorCodeAt(text, i)) {
                state.reset();
                i += 2;
            } else if (SignTextParser.isStyleCodeAt(text, i)) {
                state.applyStyleChar(text.charAt(i + 1));
                i += 2;
            } else if (SignTextParser.isResetCodeAt(text, i)) {
                state.reset();
                i += 2;
            } else {
                i += Character.charCount(text.codePointAt(i));
            }
        }
    }

    private static List<StyledCodePoint> extractStyledCodePoints(String target, StyleState state) {
        List<StyledCodePoint> out = new ArrayList<>();
        int i = 0;
        int len = target.length();
        while (i < len) {
            if (SignTextParser.isHexCodeAt(target, i)) {
                state.reset();
                i += 8;
            } else if (SignTextParser.isLegacyColorCodeAt(target, i)) {
                state.reset();
                i += 2;
            } else if (SignTextParser.isStyleCodeAt(target, i)) {
                state.applyStyleChar(target.charAt(i + 1));
                i += 2;
            } else if (SignTextParser.isResetCodeAt(target, i)) {
                state.reset();
                i += 2;
            } else {
                int cp = target.codePointAt(i);
                out.add(new StyledCodePoint(
                        cp,
                        state.bold,
                        state.italic,
                        state.underlined,
                        state.strikethrough,
                        state.obfuscated
                ));
                i += Character.charCount(cp);
            }
        }
        return out;
    }

    private static int clampByte(long value) {
        return (int) Math.max(0L, Math.min(255L, value));
    }
}
