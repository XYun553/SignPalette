package com.signpalette.logic;

import java.util.Arrays;
import java.util.Optional;

/**
 * Pure Java formatting insertion engine for sign lines.
 * Supports anti-stacking color replacement, color-before-style reordering,
 * duplicate style suppression, selection-safe insertion, and format stripping.
 */
public final class FormatCodeEngine {

    /**
     * Hard raw-character ceiling to stay safely within Minecraft's sign update packet limit.
     */
    public static final int MAX_RAW_LINE_LENGTH = 256;

    private FormatCodeEngine() {
    }

    /**
     * Immutable result of a line modification operation.
     */
    public record InsertResult(String text, int cursorPos, boolean changed) {
    }

    /**
     * Immutable result of a multi-line sign edit operation (e.g. vertical centering across all 4 sign lines).
     *
     * @param lines           updated text for each sign line
     * @param activeLine      updated active line index (follows the shifted text block)
     * @param activeCursorPos updated cursor position on {@code activeLine}
     * @param changed         whether any line text actually changed
     * @param allEmpty        whether all lines were blank before the operation
     */
    public record MultiLineEditResult(
            String[] lines,
            int activeLine,
            int activeCursorPos,
            boolean changed,
            boolean allEmpty
    ) {
    }

    /**
     * Inserts or replaces a lowercase {@code &#rrggbb} color code at {@code cursorPos}.
     */
    public static InsertResult applyColor(String line, int cursorPos, String hex6, boolean smartOrder) {
        return applyColor(line, cursorPos, cursorPos, hex6, smartOrder, false);
    }

    /**
     * Inserts or replaces a {@code &#rrggbb} color code, handling optional selection ranges and case format.
     * <ul>
     *   <li>If the selected range itself is a single color code ({@code &#rrggbb} or {@code &[0-9a-f]}), it is replaced.</li>
     *   <li>If normal text is selected, the text is preserved and the color code is inserted immediately before it.</li>
     *   <li>When {@code smartOrder} is true, contiguous style codes ({@code &k-&o}) immediately before the insertion point
     *       are kept <em>after</em> the color code so styles are not cleared by the color.</li>
     *   <li>Any color code immediately preceding that insertion slot is replaced in-place to prevent stacking.</li>
     * </ul>
     */
    public static InsertResult applyColor(
            String line,
            int cursorPos,
            int selectionPos,
            String hex6,
            boolean smartOrder,
            boolean uppercase
    ) {
        String safeLine = line == null ? "" : line;
        int clampedCursor = clampIndex(cursorPos, safeLine.length());
        int clampedSelection = clampIndex(selectionPos, safeLine.length());

        String newCode = ColorUtils.formatColorCode(hex6, uppercase);

        int start = Math.min(clampedCursor, clampedSelection);
        int end = Math.max(clampedCursor, clampedSelection);

        String before = safeLine.substring(0, start);
        String after;
        if (start != end && isSingleColorCode(safeLine, start, end)) {
            after = safeLine.substring(end);
        } else {
            after = safeLine.substring(start);
        }

        int styleStart = smartOrder ? findTrailingStyleStart(before) : before.length();
        String trailingStyles = before.substring(styleStart);
        String prefix = before.substring(0, styleStart);

        int existingColorStart = findTrailingColorStart(prefix);
        String base = existingColorStart >= 0 ? prefix.substring(0, existingColorStart) : prefix;

        String result = base + newCode + trailingStyles + after;
        int newCursor = base.length() + newCode.length() + trailingStyles.length();

        if (result.length() > MAX_RAW_LINE_LENGTH) {
            return new InsertResult(safeLine, clampedCursor, false);
        }
        boolean changed = !result.equals(safeLine);
        return new InsertResult(result, newCursor, changed);
    }

    /**
     * Replaces an existing hex color code immediately before {@code cursorPos} (or before a contiguous
     * trailing style chain when {@code smartOrder} is true). If no hex color code is present at that slot,
     * returns unchanged so exploratory dragging does not insert unexpected text.
     */
    public static InsertResult replaceExistingColorAtCursor(
            String line,
            int cursorPos,
            String hex6,
            boolean smartOrder,
            boolean uppercase
    ) {
        String safeLine = line == null ? "" : line;
        int clampedCursor = clampIndex(cursorPos, safeLine.length());
        String newCode = ColorUtils.formatColorCode(hex6, uppercase);

        String before = safeLine.substring(0, clampedCursor);
        String after = safeLine.substring(clampedCursor);

        int styleStart = smartOrder ? findTrailingStyleStart(before) : before.length();
        String trailingStyles = before.substring(styleStart);
        String prefix = before.substring(0, styleStart);

        if (prefix.length() < 8 || !SignTextParser.isHexCodeAt(prefix, prefix.length() - 8)) {
            return new InsertResult(safeLine, clampedCursor, false);
        }

        String base = prefix.substring(0, prefix.length() - 8);
        String result = base + newCode + trailingStyles + after;
        int newCursor = base.length() + newCode.length() + trailingStyles.length();

        if (result.length() > MAX_RAW_LINE_LENGTH) {
            return new InsertResult(safeLine, clampedCursor, false);
        }
        return new InsertResult(result, newCursor, !result.equals(safeLine));
    }

    /**
     * Finds the lowercase 6-digit hex color immediately preceding {@code cursorPos}
     * (skipping contiguous {@code &k-&o} style codes when {@code smartOrder} is true).
     */
    public static Optional<String> findColorCodeBeforeCursor(String line, int cursorPos, boolean smartOrder) {
        if (line == null || line.isEmpty()) {
            return Optional.empty();
        }
        int clampedCursor = clampIndex(cursorPos, line.length());
        String before = line.substring(0, clampedCursor);
        int styleStart = smartOrder ? findTrailingStyleStart(before) : before.length();
        if (styleStart >= 8 && SignTextParser.isHexCodeAt(before, styleStart - 8)) {
            return ColorUtils.normalizeHex(before.substring(styleStart - 6, styleStart), false);
        }
        return Optional.empty();
    }

    /**
     * Inserts a style or reset code ({@code l}, {@code o}, {@code n}, {@code m}, {@code k}, or {@code r})
     * at {@code cursorPos}, suppressing duplicates inside the immediately preceding contiguous style chain.
     */
    public static InsertResult applyStyle(String line, int cursorPos, char styleChar) {
        return applyStyle(line, cursorPos, cursorPos, styleChar);
    }

    /**
     * Inserts a style or reset code at the start of any active selection (preserving selected text),
     * or replaces the selection if it is a duplicate of the same code.
     */
    public static InsertResult applyStyle(String line, int cursorPos, int selectionPos, char styleChar) {
        char code = Character.toLowerCase(styleChar);
        if (!isValidStyleOrResetChar(code)) {
            throw new IllegalArgumentException("Unsupported style code: " + styleChar);
        }

        String safeLine = line == null ? "" : line;
        int clampedCursor = clampIndex(cursorPos, safeLine.length());
        int clampedSelection = clampIndex(selectionPos, safeLine.length());

        int start = Math.min(clampedCursor, clampedSelection);
        String before = safeLine.substring(0, start);
        String after = safeLine.substring(start);

        if (code == 'r') {
            if (before.length() >= 2 && SignTextParser.isResetCodeAt(before, before.length() - 2)) {
                return new InsertResult(safeLine, start, false);
            }
        } else {
            int styleStart = findTrailingStyleStart(before);
            for (int i = styleStart; i < before.length(); i += 2) {
                if (Character.toLowerCase(before.charAt(i + 1)) == code) {
                    return new InsertResult(safeLine, start, false);
                }
            }
        }

        String insert = "&" + code;
        if (safeLine.length() + insert.length() > MAX_RAW_LINE_LENGTH) {
            return new InsertResult(safeLine, clampedCursor, false);
        }

        String result = before + insert + after;
        return new InsertResult(result, start + insert.length(), true);
    }

    /**
     * Strips all valid {@code &#rrggbb} and {@code &[0-9a-fk-or]} codes from {@code line}.
     */
    public static String stripFormatCodes(String line) {
        return SignTextParser.stripFormatCodes(line);
    }

    /**
     * Clears all valid format codes in a line and returns the resulting line with cursor placed at the end.
     */
    public static InsertResult clearLineFormatting(String line) {
        String safeLine = line == null ? "" : line;
        String stripped = stripFormatCodes(safeLine);
        return new InsertResult(stripped, stripped.length(), !stripped.equals(safeLine));
    }

    /**
     * Vertically centers the non-blank line block on a sign (typically 4 lines) by shifting lines
     * {@code [firstNonBlank .. lastNonBlank]} to start at {@code (lines.length - span) / 2},
     * preserving exact line content, all format codes, and any internal blank lines.
     * <p>
     * Examples on a 4-line sign:
     * <ul>
     *   <li>1 line ({@code ["A", "", "", ""]}) → {@code ["", "A", "", ""]}</li>
     *   <li>2 lines ({@code ["A", "B", "", ""]}) → {@code ["", "A", "B", ""]}</li>
     *   <li>2 lines at bottom ({@code ["", "", "A", "B"]}) → {@code ["", "A", "B", ""]}</li>
     *   <li>3 lines at bottom ({@code ["", "A", "B", "C"]}) → {@code ["A", "B", "C", ""]}</li>
     * </ul>
     * Tracks {@code activeLine} and {@code activeCursorPos} along with the shifted block.
     */
    public static MultiLineEditResult centerLinesVertically(String[] lines, int activeLine, int activeCursorPos) {
        if (lines == null || lines.length == 0) {
            return new MultiLineEditResult(new String[0], 0, 0, false, true);
        }
        int count = lines.length;
        int clampedLine = clampIndex(activeLine, count - 1);

        int firstNonBlank = -1;
        int lastNonBlank = -1;
        for (int i = 0; i < count; i++) {
            String raw = lines[i];
            if (raw != null && !raw.isBlank()) {
                if (firstNonBlank < 0) {
                    firstNonBlank = i;
                }
                lastNonBlank = i;
            }
        }

        if (firstNonBlank < 0) {
            String[] copy = new String[count];
            for (int i = 0; i < count; i++) {
                copy[i] = lines[i] == null ? "" : lines[i];
            }
            int cur = clampIndex(activeCursorPos, copy[clampedLine].length());
            return new MultiLineEditResult(copy, clampedLine, cur, false, true);
        }

        int span = lastNonBlank - firstNonBlank + 1;
        int targetStart = (count - span) / 2;
        int shift = targetStart - firstNonBlank;

        String[] result = new String[count];
        Arrays.fill(result, "");
        for (int i = firstNonBlank; i <= lastNonBlank; i++) {
            String raw = lines[i];
            result[i + shift] = raw == null ? "" : raw;
        }

        boolean changed = false;
        for (int i = 0; i < count; i++) {
            String prev = lines[i] == null ? "" : lines[i];
            if (!prev.equals(result[i])) {
                changed = true;
                break;
            }
        }

        int newActiveLine = clampIndex(clampedLine + shift, count - 1);
        int newCursor = clampIndex(activeCursorPos, result[newActiveLine].length());
        return new MultiLineEditResult(result, newActiveLine, newCursor, changed, false);
    }

    /**
     * Prepares a single sign line for clipboard copy (preserving raw format codes).
     * Returns empty if the line is {@code null} or empty so the clipboard is not wiped needlessly.
     */
    public static Optional<String> prepareLineForCopy(String line) {
        if (line == null || line.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(line);
    }

    /**
     * Joins all sign lines with {@code \n} (preserving raw format codes and internal blank lines),
     * trimming trailing consecutive empty/whitespace-only lines.
     * Returns empty when all lines are empty or blank so the system clipboard is not overwritten.
     */
    public static Optional<String> prepareAllLinesForCopy(String[] lines) {
        if (lines == null || lines.length == 0) {
            return Optional.empty();
        }
        int lastNonBlank = -1;
        for (int i = lines.length - 1; i >= 0; i--) {
            if (lines[i] != null && !lines[i].isBlank()) {
                lastNonBlank = i;
                break;
            }
        }
        if (lastNonBlank < 0) {
            return Optional.empty();
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i <= lastNonBlank; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            if (lines[i] != null) {
                sb.append(lines[i]);
            }
        }
        return Optional.of(sb.toString());
    }

    /**
     * Extracts the effective trailing format prefix (latest color + cumulative active styles)
     * at the end of {@code line}, following Minecraft formatting semantics:
     * <ul>
     *   <li>A color code ({@code &#rrggbb} or {@code &[0-9a-f]}) updates color and clears active styles.</li>
     *   <li>A style code ({@code &[k-o]}) enables that style flag.</li>
     *   <li>A reset code ({@code &r}) clears both color and styles.</li>
     * </ul>
     * Returns {@code ""} if no color or style is active at the end of {@code line}.
     */
    public static String extractTrailingFormat(String line, boolean uppercaseHex) {
        if (line == null || line.length() < 2) {
            return "";
        }
        int hexRgb = -1;
        char legacyColor = 0;
        boolean bold = false;
        boolean italic = false;
        boolean underlined = false;
        boolean strikethrough = false;
        boolean obfuscated = false;

        int i = 0;
        int len = line.length();
        while (i < len) {
            if (line.charAt(i) == '&') {
                if (SignTextParser.isHexCodeAt(line, i)) {
                    hexRgb = ColorUtils.parseHex6At(line, i + 2);
                    legacyColor = 0;
                    bold = false;
                    italic = false;
                    underlined = false;
                    strikethrough = false;
                    obfuscated = false;
                    i += 8;
                    continue;
                }
                if (SignTextParser.isLegacyColorCodeAt(line, i)) {
                    hexRgb = -1;
                    legacyColor = Character.toLowerCase(line.charAt(i + 1));
                    bold = false;
                    italic = false;
                    underlined = false;
                    strikethrough = false;
                    obfuscated = false;
                    i += 2;
                    continue;
                }
                if (SignTextParser.isStyleCodeAt(line, i)) {
                    switch (Character.toLowerCase(line.charAt(i + 1))) {
                        case 'l' -> bold = true;
                        case 'o' -> italic = true;
                        case 'n' -> underlined = true;
                        case 'm' -> strikethrough = true;
                        case 'k' -> obfuscated = true;
                        default -> {
                        }
                    }
                    i += 2;
                    continue;
                }
                if (SignTextParser.isResetCodeAt(line, i)) {
                    hexRgb = -1;
                    legacyColor = 0;
                    bold = false;
                    italic = false;
                    underlined = false;
                    strikethrough = false;
                    obfuscated = false;
                    i += 2;
                    continue;
                }
            }
            i++;
        }

        if (hexRgb < 0 && legacyColor == 0 && !bold && !italic && !underlined && !strikethrough && !obfuscated) {
            return "";
        }
        StringBuilder sb = new StringBuilder(18);
        if (hexRgb >= 0) {
            sb.append("&#").append(ColorUtils.rgbToHex(hexRgb, uppercaseHex));
        } else if (legacyColor != 0) {
            sb.append('&').append(legacyColor);
        }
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
        return sb.toString();
    }

    /**
     * Finds the nearest effective format on the current sign starting from {@code activeLine},
     * then scanning upward lines first (natural reading/typing direction), then downward lines.
     * Returns {@code ""} if no line carries an active trailing format.
     */
    public static String findNearestSignFormat(String[] lines, int activeLine, boolean uppercaseHex) {
        if (lines == null || lines.length == 0) {
            return "";
        }
        int clamped = Math.max(0, Math.min(lines.length - 1, activeLine));
        String atActive = extractTrailingFormat(lines[clamped], uppercaseHex);
        if (!atActive.isEmpty()) {
            return atActive;
        }
        for (int i = clamped - 1; i >= 0; i--) {
            String candidate = extractTrailingFormat(lines[i], uppercaseHex);
            if (!candidate.isEmpty()) {
                return candidate;
            }
        }
        for (int i = clamped + 1; i < lines.length; i++) {
            String candidate = extractTrailingFormat(lines[i], uppercaseHex);
            if (!candidate.isEmpty()) {
                return candidate;
            }
        }
        return "";
    }

    /**
     * Extracts the 24-bit RGB color ({@code 0x00RRGGBB}) from a remembered format prefix
     * (supporting both {@code &#rrggbb} and legacy {@code &[0-9a-f]}), or returns {@code -1}
     * when the prefix has no color (empty or style-only such as {@code "&l"}).
     */
    public static int extractFormatColorRgb(String formatPrefix) {
        if (formatPrefix == null || formatPrefix.length() < 2) {
            return -1;
        }
        if (SignTextParser.isHexCodeAt(formatPrefix, 0)) {
            return ColorUtils.parseHex6At(formatPrefix, 2);
        }
        if (SignTextParser.isLegacyColorCodeAt(formatPrefix, 0)) {
            return SignTextParser.legacyColorRgb(formatPrefix.charAt(1));
        }
        return -1;
    }

    /**
     * Resolves the format prefix to auto-prepend before typing a single character into the active sign line.
     * Applies only when format memory is enabled, a remembered format exists, the line is currently empty,
     * and the incoming character is a printable non-{@code '&'} character (so manual code typing isn't doubled).
     */
    public static String resolveAutoPrefixForEmptyLine(
            String currentLine,
            boolean memoryEnabled,
            String rememberedFormat,
            int incomingCodePoint
    ) {
        if (!memoryEnabled || rememberedFormat == null || rememberedFormat.isEmpty()) {
            return "";
        }
        if (currentLine != null && !currentLine.isEmpty()) {
            return "";
        }
        if (incomingCodePoint <= 0 || incomingCodePoint == '&' || Character.isISOControl(incomingCodePoint)) {
            return "";
        }
        return rememberedFormat;
    }

    /**
     * Resolves the format prefix to auto-prepend before pasting clipboard text into an empty sign line.
     * Skips prepending when the pasted text already starts with a valid color or reset code.
     */
    public static String resolveAutoPrefixForPaste(
            String currentLine,
            boolean memoryEnabled,
            String rememberedFormat,
            String clipboardText
    ) {
        if (!memoryEnabled || rememberedFormat == null || rememberedFormat.isEmpty()) {
            return "";
        }
        if (currentLine != null && !currentLine.isEmpty()) {
            return "";
        }
        if (clipboardText == null || clipboardText.isEmpty()) {
            return "";
        }
        if (SignTextParser.isHexCodeAt(clipboardText, 0)
                || SignTextParser.isLegacyColorCodeAt(clipboardText, 0)
                || SignTextParser.isResetCodeAt(clipboardText, 0)) {
            return "";
        }
        return rememberedFormat;
    }

    /**
     * Returns whether {@code code} is one of {@code k, l, m, n, o, r} (case-insensitive).
     */
    public static boolean isValidStyleOrResetChar(char code) {
        char lower = Character.toLowerCase(code);
        return (lower >= 'k' && lower <= 'o') || lower == 'r';
    }

    private static int findTrailingStyleStart(String before) {
        int pos = before.length();
        while (pos >= 2 && SignTextParser.isStyleCodeAt(before, pos - 2)) {
            pos -= 2;
        }
        return pos;
    }

    private static int findTrailingColorStart(String prefix) {
        int len = prefix.length();
        if (len >= 8 && SignTextParser.isHexCodeAt(prefix, len - 8)) {
            return len - 8;
        }
        if (len >= 2 && SignTextParser.isLegacyColorCodeAt(prefix, len - 2)) {
            return len - 2;
        }
        return -1;
    }

    private static boolean isSingleColorCode(String s, int start, int end) {
        int len = end - start;
        if (len == 8) {
            return SignTextParser.isHexCodeAt(s, start);
        }
        if (len == 2) {
            return SignTextParser.isLegacyColorCodeAt(s, start);
        }
        return false;
    }

    private static int clampIndex(int index, int length) {
        return Math.max(0, Math.min(length, index));
    }
}
