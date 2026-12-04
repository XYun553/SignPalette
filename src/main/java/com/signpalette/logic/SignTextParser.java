package com.signpalette.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Parses {@code &#rrggbb} and {@code &[0-9a-fk-or]} sign format codes into styled spans,
 * and strips valid format codes without touching literal {@code &} characters.
 */
public final class SignTextParser {

    private SignTextParser() {
    }

    /**
     * A contiguous run of visible sign text sharing a single color and style state.
     * {@code rgbColor} is {@code null} when using the default uncolored sign/preview color.
     */
    public record TextSpan(
            String text,
            Integer rgbColor,
            boolean bold,
            boolean italic,
            boolean underlined,
            boolean strikethrough,
            boolean obfuscated
    ) {
    }

    /**
     * Parses a raw sign line following Minecraft's exact formatting semantics:
     * color codes ({@code &#rrggbb} or {@code &[0-9a-f]}) replace the active color and reset all styles;
     * style codes ({@code &k-&o}) stack on top of the active color; {@code &r} resets color and styles.
     * Invalid or incomplete {@code &} sequences are kept as literal text.
     */
    public static List<TextSpan> parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }

        List<TextSpan> spans = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();

        Integer color = null;
        boolean bold = false;
        boolean italic = false;
        boolean underlined = false;
        boolean strikethrough = false;
        boolean obfuscated = false;

        int i = 0;
        int len = raw.length();
        while (i < len) {
            if (isHexCodeAt(raw, i)) {
                flushSpan(spans, buffer, color, bold, italic, underlined, strikethrough, obfuscated);
                color = Integer.parseInt(raw.substring(i + 2, i + 8), 16);
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 8;
            } else if (isLegacyColorCodeAt(raw, i)) {
                flushSpan(spans, buffer, color, bold, italic, underlined, strikethrough, obfuscated);
                color = legacyColorRgb(Character.toLowerCase(raw.charAt(i + 1)));
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 2;
            } else if (isStyleCodeAt(raw, i)) {
                flushSpan(spans, buffer, color, bold, italic, underlined, strikethrough, obfuscated);
                switch (Character.toLowerCase(raw.charAt(i + 1))) {
                    case 'l' -> bold = true;
                    case 'o' -> italic = true;
                    case 'n' -> underlined = true;
                    case 'm' -> strikethrough = true;
                    case 'k' -> obfuscated = true;
                    default -> {
                    }
                }
                i += 2;
            } else if (isResetCodeAt(raw, i)) {
                flushSpan(spans, buffer, color, bold, italic, underlined, strikethrough, obfuscated);
                color = null;
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 2;
            } else {
                buffer.append(raw.charAt(i));
                i++;
            }
        }

        flushSpan(spans, buffer, color, bold, italic, underlined, strikethrough, obfuscated);
        return spans;
    }

    /**
     * Removes only valid {@code &#[0-9a-fA-F]{6}} and {@code &[0-9a-fk-orA-FK-OR]} codes,
     * preserving literal {@code &} characters such as in {@code "A&B"} or incomplete {@code "&#123"}.
     */
    public static String stripFormatCodes(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = null;
        int i = 0;
        int len = raw.length();
        while (i < len) {
            if (isHexCodeAt(raw, i)) {
                if (out == null) {
                    out = new StringBuilder(len);
                    out.append(raw, 0, i);
                }
                i += 8;
            } else if (isAnyLegacyCodeAt(raw, i)) {
                if (out == null) {
                    out = new StringBuilder(len);
                    out.append(raw, 0, i);
                }
                i += 2;
            } else {
                if (out != null) {
                    out.append(raw.charAt(i));
                }
                i++;
            }
        }
        return out == null ? raw : out.toString();
    }

    /**
     * Returns true if {@code raw} contains at least one valid hex or legacy format code.
     */
    public static boolean hasFormatCodes(String raw) {
        if (raw == null || raw.length() < 2) {
            return false;
        }
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            if (raw.charAt(i) == '&' && (isHexCodeAt(raw, i) || isAnyLegacyCodeAt(raw, i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether {@code s} contains a valid 8-char {@code &#rrggbb} code starting at {@code index}.
     */
    public static boolean isHexCodeAt(String s, int index) {
        if (s == null || index < 0 || index + 8 > s.length()) {
            return false;
        }
        if (s.charAt(index) != '&' || s.charAt(index + 1) != '#') {
            return false;
        }
        for (int i = 2; i < 8; i++) {
            if (!ColorUtils.isHexDigit(s.charAt(index + i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether {@code s} contains a valid 2-char legacy color code {@code &[0-9a-fA-F]} at {@code index}.
     */
    public static boolean isLegacyColorCodeAt(String s, int index) {
        if (s == null || index < 0 || index + 2 > s.length() || s.charAt(index) != '&') {
            return false;
        }
        return ColorUtils.isHexDigit(s.charAt(index + 1));
    }

    /**
     * Checks whether {@code s} contains a valid 2-char style code {@code &[k-oK-O]} at {@code index}.
     */
    public static boolean isStyleCodeAt(String s, int index) {
        if (s == null || index < 0 || index + 2 > s.length() || s.charAt(index) != '&') {
            return false;
        }
        char c = Character.toLowerCase(s.charAt(index + 1));
        return c >= 'k' && c <= 'o';
    }

    /**
     * Checks whether {@code s} contains a valid 2-char reset code {@code &[rR]} at {@code index}.
     */
    public static boolean isResetCodeAt(String s, int index) {
        if (s == null || index < 0 || index + 2 > s.length() || s.charAt(index) != '&') {
            return false;
        }
        char c = s.charAt(index + 1);
        return c == 'r' || c == 'R';
    }

    /**
     * Checks whether {@code s} contains any valid 2-char legacy code {@code &[0-9a-fk-orA-FK-OR]} at {@code index}.
     */
    public static boolean isAnyLegacyCodeAt(String s, int index) {
        return isLegacyColorCodeAt(s, index) || isStyleCodeAt(s, index) || isResetCodeAt(s, index);
    }

    /**
     * Returns the Minecraft 24-bit RGB value for a lowercase legacy color character {@code 0-9}, {@code a-f}.
     */
    public static int legacyColorRgb(char code) {
        return switch (Character.toLowerCase(code)) {
            case '0' -> 0x000000;
            case '1' -> 0x0000AA;
            case '2' -> 0x00AA00;
            case '3' -> 0x00AAAA;
            case '4' -> 0xAA0000;
            case '5' -> 0xAA00AA;
            case '6' -> 0xFFAA00;
            case '7' -> 0xAAAAAA;
            case '8' -> 0x555555;
            case '9' -> 0x5555FF;
            case 'a' -> 0x55FF55;
            case 'b' -> 0x55FFFF;
            case 'c' -> 0xFF5555;
            case 'd' -> 0xFF55FF;
            case 'e' -> 0xFFFF55;
            case 'f' -> 0xFFFFFF;
            default -> throw new IllegalArgumentException("Invalid legacy color code: " + code);
        };
    }

    private static void flushSpan(
            List<TextSpan> spans,
            StringBuilder buffer,
            Integer color,
            boolean bold,
            boolean italic,
            boolean underlined,
            boolean strikethrough,
            boolean obfuscated
    ) {
        if (buffer.isEmpty()) {
            return;
        }
        String text = buffer.toString();
        buffer.setLength(0);
        if (!spans.isEmpty()) {
            TextSpan last = spans.getLast();
            if (java.util.Objects.equals(last.rgbColor(), color)
                    && last.bold() == bold
                    && last.italic() == italic
                    && last.underlined() == underlined
                    && last.strikethrough() == strikethrough
                    && last.obfuscated() == obfuscated) {
                spans.set(spans.size() - 1, new TextSpan(
                        last.text() + text,
                        color,
                        bold,
                        italic,
                        underlined,
                        strikethrough,
                        obfuscated
                ));
                return;
            }
        }
        spans.add(new TextSpan(text, color, bold, italic, underlined, strikethrough, obfuscated));
    }
}
