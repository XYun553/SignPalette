package com.signpalette.logic;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class FormatCodeEngineTest {

    @Test
    void insertColorIntoEmptyLineAndAtEnd() {
        FormatCodeEngine.InsertResult r1 = FormatCodeEngine.applyColor("", 0, "eeaa6b", true);
        assertEquals("&#eeaa6b", r1.text());
        assertEquals(8, r1.cursorPos());
        assertTrue(r1.changed());

        FormatCodeEngine.InsertResult r2 = FormatCodeEngine.applyColor("你好", 2, "EEAA6B", true);
        assertEquals("你好&#eeaa6b", r2.text());
        assertEquals(10, r2.cursorPos());
        assertTrue(r2.changed());

        FormatCodeEngine.InsertResult r3 = FormatCodeEngine.applyColor("", 0, 0, "eeaa6b", true, true);
        assertEquals("&#EEAA6B", r3.text());
        assertEquals(8, r3.cursorPos());
        assertTrue(r3.changed());
    }

    @Test
    void consecutiveColorReplacesInsteadOfStacking() {
        FormatCodeEngine.InsertResult r1 = FormatCodeEngine.applyColor("你好&#ff0000", 10, "eeaa6b", true);
        assertEquals("你好&#eeaa6b", r1.text());
        assertEquals(10, r1.cursorPos());
        assertTrue(r1.changed());

        // Same color again is idempotent
        FormatCodeEngine.InsertResult r2 = FormatCodeEngine.applyColor("你好&#eeaa6b", 10, "eeaa6b", true);
        assertEquals("你好&#eeaa6b", r2.text());
        assertEquals(10, r2.cursorPos());
        assertFalse(r2.changed());

        // Legacy color code immediately before cursor is also replaced
        FormatCodeEngine.InsertResult r3 = FormatCodeEngine.applyColor("你好&c", 4, "eeaa6b", true);
        assertEquals("你好&#eeaa6b", r3.text());
        assertEquals(10, r3.cursorPos());
        assertTrue(r3.changed());
    }

    @Test
    void smartStyleOrderReordersColorBeforeTrailingStyles() {
        FormatCodeEngine.InsertResult r1 = FormatCodeEngine.applyColor("&l", 2, "eeaa6b", true);
        assertEquals("&#eeaa6b&l", r1.text());
        assertEquals(10, r1.cursorPos());
        assertTrue(r1.changed());

        FormatCodeEngine.InsertResult r2 = FormatCodeEngine.applyColor("&l&o", 4, "eeaa6b", true);
        assertEquals("&#eeaa6b&l&o", r2.text());
        assertEquals(12, r2.cursorPos());
        assertTrue(r2.changed());

        FormatCodeEngine.InsertResult r3 = FormatCodeEngine.applyColor("&#ffffff&l", 10, "eeaa6b", true);
        assertEquals("&#eeaa6b&l", r3.text());
        assertEquals(10, r3.cursorPos());
        assertTrue(r3.changed());

        FormatCodeEngine.InsertResult r4 = FormatCodeEngine.applyColor("&#ffffff&l&n文字", 12, "eeaa6b", true);
        assertEquals("&#eeaa6b&l&n文字", r4.text());
        assertEquals(12, r4.cursorPos());
        assertTrue(r4.changed());

        // With smartOrder disabled, insert directly at cursor
        FormatCodeEngine.InsertResult r5 = FormatCodeEngine.applyColor("&l", 2, "eeaa6b", false);
        assertEquals("&l&#eeaa6b", r5.text());
        assertEquals(10, r5.cursorPos());
        assertTrue(r5.changed());
    }

    @Test
    void duplicateStyleIsIgnored() {
        FormatCodeEngine.InsertResult r1 = FormatCodeEngine.applyStyle("&#eeaa6b&l", 10, 'l');
        assertEquals("&#eeaa6b&l", r1.text());
        assertEquals(10, r1.cursorPos());
        assertFalse(r1.changed());

        // Case-insensitive duplicate inside contiguous style chain
        FormatCodeEngine.InsertResult r2 = FormatCodeEngine.applyStyle("&#eeaa6b&L&o", 12, 'l');
        assertEquals("&#eeaa6b&L&o", r2.text());
        assertEquals(12, r2.cursorPos());
        assertFalse(r2.changed());

        // Different style stacks cleanly
        FormatCodeEngine.InsertResult r3 = FormatCodeEngine.applyStyle("&#eeaa6b&l", 10, 'o');
        assertEquals("&#eeaa6b&l&o", r3.text());
        assertEquals(12, r3.cursorPos());
        assertTrue(r3.changed());

        // Duplicate reset suppressed
        FormatCodeEngine.InsertResult r4 = FormatCodeEngine.applyStyle("你好&r", 4, 'r');
        assertEquals("你好&r", r4.text());
        assertFalse(r4.changed());

        // Allowed again after reset
        FormatCodeEngine.InsertResult r5 = FormatCodeEngine.applyStyle("&l你好&r", 6, 'l');
        assertEquals("&l你好&r&l", r5.text());
        assertEquals(8, r5.cursorPos());
        assertTrue(r5.changed());
    }

    @Test
    void selectionHandlingAndOutOfBoundsClamping() {
        // Selecting normal text preserves text and inserts color before selection
        FormatCodeEngine.InsertResult r1 = FormatCodeEngine.applyColor("你好世界", 4, 2, "eeaa6b", true, false);
        assertEquals("你好&#eeaa6b世界", r1.text());
        assertEquals(10, r1.cursorPos());
        assertTrue(r1.changed());

        // Selecting an exact hex color code replaces that code
        FormatCodeEngine.InsertResult r2 = FormatCodeEngine.applyColor("你好&#ff0000世界", 2, 10, "eeaa6b", true, false);
        assertEquals("你好&#eeaa6b世界", r2.text());
        assertEquals(10, r2.cursorPos());
        assertTrue(r2.changed());

        // Selecting normal text with style inserts before selection
        FormatCodeEngine.InsertResult r3 = FormatCodeEngine.applyStyle("你好世界", 4, 2, 'l');
        assertEquals("你好&l世界", r3.text());
        assertEquals(4, r3.cursorPos());
        assertTrue(r3.changed());

        // Out-of-bounds cursor indices clamp safely
        FormatCodeEngine.InsertResult r4 = FormatCodeEngine.applyColor("abc", -5, "112233", true);
        assertEquals("&#112233abc", r4.text());
        assertEquals(8, r4.cursorPos());

        FormatCodeEngine.InsertResult r5 = FormatCodeEngine.applyColor("abc", 999, "112233", true);
        assertEquals("abc&#112233", r5.text());
        assertEquals(11, r5.cursorPos());
    }

    @Test
    void replaceExistingColorAtCursorOnlyModifiesExistingHex() {
        // No hex color at cursor -> no insertion
        FormatCodeEngine.InsertResult none = FormatCodeEngine.replaceExistingColorAtCursor("你好", 2, "eeaa6b", true, false);
        assertEquals("你好", none.text());
        assertFalse(none.changed());

        // Existing hex followed by style -> replaces hex and keeps style
        FormatCodeEngine.InsertResult updated = FormatCodeEngine.replaceExistingColorAtCursor("&#112233&l&o", 12, "eeaa6b", true, false);
        assertEquals("&#eeaa6b&l&o", updated.text());
        assertEquals(12, updated.cursorPos());
        assertTrue(updated.changed());

        assertEquals(Optional.of("112233"), FormatCodeEngine.findColorCodeBeforeCursor("&#112233&l", 10, true));
        assertEquals(Optional.empty(), FormatCodeEngine.findColorCodeBeforeCursor("&#112233&l", 10, false));
    }

    @Test
    void clearLineFormattingAndMaxLengthGuard() {
        FormatCodeEngine.InsertResult cleared = FormatCodeEngine.clearLineFormatting("&#eeaa6b&lA & B&r");
        assertEquals("A & B", cleared.text());
        assertEquals(5, cleared.cursorPos());
        assertTrue(cleared.changed());

        FormatCodeEngine.InsertResult alreadyPlain = FormatCodeEngine.clearLineFormatting("AT&T");
        assertEquals("AT&T", alreadyPlain.text());
        assertFalse(alreadyPlain.changed());

        String maxLen = "a".repeat(FormatCodeEngine.MAX_RAW_LINE_LENGTH);
        FormatCodeEngine.InsertResult blockedColor = FormatCodeEngine.applyColor(maxLen, maxLen.length(), "eeaa6b", true);
        assertFalse(blockedColor.changed());
        assertEquals(maxLen, blockedColor.text());

        FormatCodeEngine.InsertResult blockedStyle = FormatCodeEngine.applyStyle(maxLen, maxLen.length(), 'l');
        assertFalse(blockedStyle.changed());
        assertEquals(maxLen, blockedStyle.text());
    }

    @Test
    void prepareCopyPreservesRawCodesAndTrimsTrailingBlankLines() {
        assertEquals(Optional.empty(), FormatCodeEngine.prepareLineForCopy(null));
        assertEquals(Optional.empty(), FormatCodeEngine.prepareLineForCopy(""));
        assertEquals(Optional.of("&#eeaa6b&l标题"), FormatCodeEngine.prepareLineForCopy("&#eeaa6b&l标题"));

        assertEquals(Optional.empty(), FormatCodeEngine.prepareAllLinesForCopy(null));
        assertEquals(Optional.empty(), FormatCodeEngine.prepareAllLinesForCopy(new String[]{"", "   ", "", ""}));
        assertEquals(
                Optional.of("&#ff6b6b第一行"),
                FormatCodeEngine.prepareAllLinesForCopy(new String[]{"&#ff6b6b第一行", "", "  ", ""})
        );
        // Preserves intermediate empty line while trimming trailing blanks
        assertEquals(
                Optional.of("第一行\n\n&l第三行"),
                FormatCodeEngine.prepareAllLinesForCopy(new String[]{"第一行", "", "&l第三行", "   "})
        );
        assertEquals(
                Optional.of("1\n2\n3\n4"),
                FormatCodeEngine.prepareAllLinesForCopy(new String[]{"1", "2", "3", "4"})
        );
    }
}
