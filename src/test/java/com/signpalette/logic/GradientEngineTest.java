package com.signpalette.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GradientEngineTest {

    @Test
    void basicLinearRgbGradientMatchesExactInterpolation() {
        GradientEngine.GradientResult res = GradientEngine.applyGradient("vippp", "ff6b6b", "4ecdc4", false);
        assertEquals(GradientEngine.Status.SUCCESS, res.status());
        assertTrue(res.changed());
        assertEquals("&#ff6b6bv&#d38481i&#a79c98p&#7ab5aep&#4ecdc4p", res.text());
        assertEquals(res.text().length(), res.cursorPos());

        GradientEngine.GradientResult upper = GradientEngine.applyGradient("ab", "ff6b6b", "4ecdc4", true);
        assertEquals("&#FF6B6Ba&#4ECDC4b", upper.text());
    }

    @Test
    void handlesMixedChineseEnglishAndEmojiCodePoints() {
        GradientEngine.GradientResult res = GradientEngine.applyGradient("你好A🌟", "000000", "ffffff", false);
        assertEquals(GradientEngine.Status.SUCCESS, res.status());
        assertEquals("&#000000你&#555555好&#aaaaaaA&#ffffff🌟", res.text());
        assertEquals("你好A🌟", SignTextParser.stripFormatCodes(res.text()));
    }

    @Test
    void preservesBoldAndItalicStylesAcrossEveryCharacterAndReapply() {
        GradientEngine.GradientResult bold = GradientEngine.applyGradient("&#112233&l&o你好", "ff0000", "0000ff", false);
        assertEquals(GradientEngine.Status.SUCCESS, bold.status());
        assertEquals("&#ff0000&l&o你&#0000ff&l&o好", bold.text());

        // Re-applying a new gradient onto an already gradient-styled bold line keeps &l&o intact
        GradientEngine.GradientResult reapplied = GradientEngine.applyGradient(bold.text(), "00ff00", "ffff00", false);
        assertEquals(GradientEngine.Status.SUCCESS, reapplied.status());
        assertEquals("&#00ff00&l&o你&#ffff00&l&o好", reapplied.text());

        // Partial style change mid-line is preserved per character
        GradientEngine.GradientResult mixed = GradientEngine.applyGradient("&lA&oB&rC", "000000", "ffffff", false);
        assertEquals("&#000000&lA&#808080&l&oB&#ffffffC", mixed.text());
    }

    @Test
    void skipsWhitespaceWithoutUnderlineOrStrikethrough() {
        GradientEngine.GradientResult res = GradientEngine.applyGradient("A B", "ff0000", "0000ff", false);
        assertEquals(GradientEngine.Status.SUCCESS, res.status());
        assertEquals("&#ff0000A &#0000ffB", res.text());

        GradientEngine.GradientResult boldSpace = GradientEngine.applyGradient("&lA  B", "ff0000", "0000ff", false);
        assertEquals("&#ff0000&lA  &#0000ff&lB", boldSpace.text());
    }

    @Test
    void colorsWhitespaceWhenUnderlinedOrStrikethrough() {
        GradientEngine.GradientResult underlined = GradientEngine.applyGradient("&nA B", "000000", "ffffff", false);
        assertEquals(GradientEngine.Status.SUCCESS, underlined.status());
        assertEquals("&#000000&nA&#808080&n &#ffffff&nB", underlined.text());

        GradientEngine.GradientResult strike = GradientEngine.applyGradient("&mA B", "000000", "ffffff", false);
        assertEquals(GradientEngine.Status.SUCCESS, strike.status());
        assertEquals("&#000000&mA&#808080&m &#ffffff&mB", strike.text());
    }

    @Test
    void singleCharacterUsesStartColorAndEmptyReturnsEmptyStatus() {
        GradientEngine.GradientResult single = GradientEngine.applyGradient("汉", "ff6b6b", "4ecdc4", false);
        assertEquals(GradientEngine.Status.SUCCESS, single.status());
        assertEquals("&#ff6b6b汉", single.text());

        GradientEngine.GradientResult singleWithSpaces = GradientEngine.applyGradient("  汉  ", "ff6b6b", "4ecdc4", false);
        assertEquals("  &#ff6b6b汉  ", singleWithSpaces.text());

        assertEquals(GradientEngine.Status.EMPTY_TEXT,
                GradientEngine.applyGradient("", "ff6b6b", "4ecdc4", false).status());
        assertEquals(GradientEngine.Status.EMPTY_TEXT,
                GradientEngine.applyGradient("&#ff0000&l&o", "ff6b6b", "4ecdc4", false).status());
        assertEquals(GradientEngine.Status.EMPTY_TEXT,
                GradientEngine.applyGradient("   ", "ff6b6b", "4ecdc4", false).status());
    }

    @Test
    void appliesOnlyToSelectedRangeAndInheritsPrefixStyle() {
        String raw = "前缀&lAB后缀";
        // Select "AB" (indices 4..6)
        GradientEngine.GradientResult res = GradientEngine.applyGradient(raw, 4, 6, "ff0000", "0000ff", false);
        assertEquals(GradientEngine.Status.SUCCESS, res.status());
        assertEquals("前缀&l&#ff0000&lA&#0000ff&lB后缀", res.text());
        assertEquals("前缀&l&#ff0000&lA&#0000ff&lB".length(), res.cursorPos());
    }

    @Test
    void blocksWhenGeneratedLengthExceedsMaxLimit() {
        // 30 chars * 9 chars each = 270 > 256
        String longText = "a".repeat(30);
        GradientEngine.GradientResult res = GradientEngine.applyGradient(longText, "ff6b6b", "4ecdc4", false);
        assertEquals(GradientEngine.Status.EXCEEDS_MAX_LENGTH, res.status());
        assertFalse(res.changed());
        assertEquals(longText, res.text());
    }
}
