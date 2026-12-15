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

    @Test
    void centerLinesVerticallyCentersOneTwoThreeAndFourLineBlocks() {
        // 1 line on row 0 -> shifts down to row 1, active line and cursor follow
        FormatCodeEngine.MultiLineEditResult oneFromTop = FormatCodeEngine.centerLinesVertically(
                new String[]{"&#26de81&l商店", "", "", ""}, 0, 11
        );
        assertFalse(oneFromTop.allEmpty());
        assertTrue(oneFromTop.changed());
        assertArrayEquals(new String[]{"", "&#26de81&l商店", "", ""}, oneFromTop.lines());
        assertEquals(1, oneFromTop.activeLine());
        assertEquals(11, oneFromTop.activeCursorPos());

        // 1 line on row 3 -> shifts up to row 1
        FormatCodeEngine.MultiLineEditResult oneFromBottom = FormatCodeEngine.centerLinesVertically(
                new String[]{"", "", "", "底行文字"}, 3, 2
        );
        assertTrue(oneFromBottom.changed());
        assertArrayEquals(new String[]{"", "底行文字", "", ""}, oneFromBottom.lines());
        assertEquals(1, oneFromBottom.activeLine());
        assertEquals(2, oneFromBottom.activeCursorPos());

        // 2 lines on rows 0..1 -> exact symmetric center on rows 1..2
        FormatCodeEngine.MultiLineEditResult twoFromTop = FormatCodeEngine.centerLinesVertically(
                new String[]{"&#eeaa6b标题", "&l二楼", "", ""}, 1, 4
        );
        assertTrue(twoFromTop.changed());
        assertArrayEquals(new String[]{"", "&#eeaa6b标题", "&l二楼", ""}, twoFromTop.lines());
        assertEquals(2, twoFromTop.activeLine());
        assertEquals(4, twoFromTop.activeCursorPos());

        // 2 lines on rows 2..3 -> shifts up to rows 1..2
        FormatCodeEngine.MultiLineEditResult twoFromBottom = FormatCodeEngine.centerLinesVertically(
                new String[]{"", "", "第一行", "第二行"}, 2, 3
        );
        assertTrue(twoFromBottom.changed());
        assertArrayEquals(new String[]{"", "第一行", "第二行", ""}, twoFromBottom.lines());
        assertEquals(1, twoFromBottom.activeLine());
        assertEquals(3, twoFromBottom.activeCursorPos());

        // 3 lines at bottom (rows 1..3) -> shifts up to rows 0..2, preserving internal blank line
        FormatCodeEngine.MultiLineEditResult threeWithGap = FormatCodeEngine.centerLinesVertically(
                new String[]{"", "标题", "", "价格"}, 3, 2
        );
        assertTrue(threeWithGap.changed());
        assertArrayEquals(new String[]{"标题", "", "价格", ""}, threeWithGap.lines());
        assertEquals(2, threeWithGap.activeLine());
        assertEquals(2, threeWithGap.activeCursorPos());

        // All 4 lines filled -> already centered (changed == false)
        FormatCodeEngine.MultiLineEditResult full = FormatCodeEngine.centerLinesVertically(
                new String[]{"1", "2", "3", "4"}, 2, 1
        );
        assertFalse(full.allEmpty());
        assertFalse(full.changed());
        assertEquals(2, full.activeLine());
    }

    @Test
    void centerLinesVerticallyHandlesEmptyBlankOuterLinesAndAlreadyCentered() {
        // All empty or whitespace-only -> allEmpty == true, changed == false
        FormatCodeEngine.MultiLineEditResult allBlank = FormatCodeEngine.centerLinesVertically(
                new String[]{"", "   ", "\t", ""}, 1, 0
        );
        assertTrue(allBlank.allEmpty());
        assertFalse(allBlank.changed());

        // Already centered 2-line block -> changed == false
        FormatCodeEngine.MultiLineEditResult alreadyCentered = FormatCodeEngine.centerLinesVertically(
                new String[]{"", "&#eeaa6b欢迎", "&l二楼商店", ""}, 2, 6
        );
        assertFalse(alreadyCentered.allEmpty());
        assertFalse(alreadyCentered.changed());
        assertEquals(2, alreadyCentered.activeLine());
        assertEquals(6, alreadyCentered.activeCursorPos());

        // Stray whitespace-only outer lines are cleaned while centered lines stay intact
        FormatCodeEngine.MultiLineEditResult strayOuterSpaces = FormatCodeEngine.centerLinesVertically(
                new String[]{"  ", "标题", "副标题", "   "}, 1, 2
        );
        assertFalse(strayOuterSpaces.allEmpty());
        assertTrue(strayOuterSpaces.changed());
        assertArrayEquals(new String[]{"", "标题", "副标题", ""}, strayOuterSpaces.lines());
        assertEquals(1, strayOuterSpaces.activeLine());
        assertEquals(2, strayOuterSpaces.activeCursorPos());
    }

    @Test
    void extractTrailingFormatFollowsMinecraftColorStyleAndResetRules() {
        assertEquals("", FormatCodeEngine.extractTrailingFormat(null, false));
        assertEquals("", FormatCodeEngine.extractTrailingFormat("", false));
        assertEquals("", FormatCodeEngine.extractTrailingFormat("普通文字 A & B", false));

        // Hex color + stacked styles in deterministic order
        assertEquals("&#26de81", FormatCodeEngine.extractTrailingFormat("&#26de81绿色文字", false));
        assertEquals("&#26DE81&l&o", FormatCodeEngine.extractTrailingFormat("&#26de81&o&l粗斜体", true));

        // Subsequent color resets earlier styles per Minecraft rules
        assertEquals("&#54a0ff", FormatCodeEngine.extractTrailingFormat("&#26de81&l前段&#54a0ff后段", false));
        assertEquals("&#54a0ff&n", FormatCodeEngine.extractTrailingFormat("&#26de81&l前段&#54a0ff&n后段", false));

        // Reset clears both color and style; subsequent style applies cleanly
        assertEquals("", FormatCodeEngine.extractTrailingFormat("&#26de81&l标题&r正文", false));
        assertEquals("&l", FormatCodeEngine.extractTrailingFormat("&#26de81&l标题&r&l新段", false));

        // Legacy color codes and style-only lines
        assertEquals("&a&l", FormatCodeEngine.extractTrailingFormat("&A&L绿色加粗", false));
        assertEquals("&o&n", FormatCodeEngine.extractTrailingFormat("&n&o斜体下划线", false));

        // Extract preview RGB for color indicator dot
        assertEquals(0x26DE81, FormatCodeEngine.extractFormatColorRgb("&#26de81&l"));
        assertEquals(0x55FF55, FormatCodeEngine.extractFormatColorRgb("&a&l"));
        assertEquals(-1, FormatCodeEngine.extractFormatColorRgb("&l&o"));
        assertEquals(-1, FormatCodeEngine.extractFormatColorRgb(""));
    }

    @Test
    void findNearestSignFormatScansCurrentThenUpwardThenDownward() {
        String[] sign = {"&#26de81&l标题", "", "&#ff6b6b底行", ""};
        // On empty line 1 -> picks line 0 above first
        assertEquals("&#26de81&l", FormatCodeEngine.findNearestSignFormat(sign, 1, false));
        // On non-empty line 2 -> picks line 2 itself
        assertEquals("&#ff6b6b", FormatCodeEngine.findNearestSignFormat(sign, 2, false));
        // On empty line 3 -> picks line 2 above
        assertEquals("&#ff6b6b", FormatCodeEngine.findNearestSignFormat(sign, 3, false));

        // When only a lower line has formatting, falls back to scanning downward
        String[] bottomOnly = {"", "", "&b青色", ""};
        assertEquals("&b", FormatCodeEngine.findNearestSignFormat(bottomOnly, 0, false));

        // Brand-new empty sign returns empty
        assertEquals("", FormatCodeEngine.findNearestSignFormat(new String[]{"", "", "", ""}, 0, false));
    }

    @Test
    void resolveAutoPrefixAppliesOnlyOnEmptyLineAndAvoidsDoubleCodes() {
        // Enabled + remembered format + empty line + normal char -> auto-prepends
        assertEquals("&#26de81&l", FormatCodeEngine.resolveAutoPrefixForEmptyLine("", true, "&#26de81&l", '你'));
        assertEquals("&#26de81", FormatCodeEngine.resolveAutoPrefixForEmptyLine("", true, "&#26de81", 'A'));

        // Disabled or empty remembered format -> no prefix
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForEmptyLine("", false, "&#26de81", 'A'));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForEmptyLine("", true, "", 'A'));

        // Non-empty line -> never double-inserts
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForEmptyLine("&#26de81a", true, "&#26de81", 'b'));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForEmptyLine("plain", true, "&#26de81", 'b'));

        // Typing '&' manually or control char -> skips auto-prefix
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForEmptyLine("", true, "&#26de81", '&'));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForEmptyLine("", true, "&#26de81", '\n'));

        // Paste onto empty line: prepends for plain text, skips when clipboard already starts with color/reset
        assertEquals("&#26de81&l", FormatCodeEngine.resolveAutoPrefixForPaste("", true, "&#26de81&l", "第二行"));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForPaste("", true, "&#26de81&l", "&#ff0000红字"));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForPaste("", true, "&#26de81&l", "&c红字"));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForPaste("", true, "&#26de81&l", "&r重置"));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForPaste("已有文字", true, "&#26de81&l", "粘贴"));
        assertEquals("", FormatCodeEngine.resolveAutoPrefixForPaste("", false, "&#26de81&l", "第二行"));
    }
}
