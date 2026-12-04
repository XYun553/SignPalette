package com.signpalette.logic;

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
