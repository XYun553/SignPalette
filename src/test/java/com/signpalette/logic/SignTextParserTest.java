package com.signpalette.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SignTextParserTest {

    @Test
    void stripFormatCodesPreservesLiteralAmpersands() {
        assertEquals("", SignTextParser.stripFormatCodes(null));
        assertEquals("", SignTextParser.stripFormatCodes(""));
        assertEquals("A & B", SignTextParser.stripFormatCodes("A & B"));
        assertEquals("X&Y", SignTextParser.stripFormatCodes("X&Y"));
        assertEquals("AT&T & Co.", SignTextParser.stripFormatCodes("AT&T & Co."));
        assertEquals("&#123 &g &", SignTextParser.stripFormatCodes("&#123 &g &"));
        assertEquals("&#zzzzzz", SignTextParser.stripFormatCodes("&#zzzzzz"));
        assertEquals("测试告示牌长文本内容", SignTextParser.stripFormatCodes("&#eeaa6b&l测试告示牌长文本内容"));
        assertEquals("你好世界", SignTextParser.stripFormatCodes("&#FF00AA&l&o你好&r&c&n世界"));
        assertEquals("A & B", SignTextParser.stripFormatCodes("&#112233A & B&r"));
        // Uppercase legacy codes (&B, &L, &R) match &[0-9a-fk-orA-FK-OR]
        assertEquals("水蓝", SignTextParser.stripFormatCodes("&B&L水蓝&R"));
    }

    @Test
    void parseFollowsMinecraftColorResetsStyleRules() {
        List<SignTextParser.TextSpan> spans = SignTextParser.parse("&l粗体&#eeaa6b普通&o斜体&l粗斜&r重置");
        assertEquals(5, spans.size());

        assertEquals(new SignTextParser.TextSpan("粗体", null, true, false, false, false, false), spans.get(0));
        assertEquals(new SignTextParser.TextSpan("普通", 0xeeaa6b, false, false, false, false, false), spans.get(1));
        assertEquals(new SignTextParser.TextSpan("斜体", 0xeeaa6b, false, true, false, false, false), spans.get(2));
        assertEquals(new SignTextParser.TextSpan("粗斜", 0xeeaa6b, true, true, false, false, false), spans.get(3));
        assertEquals(new SignTextParser.TextSpan("重置", null, false, false, false, false, false), spans.get(4));
    }

    @Test
    void parseHandlesLegacyColorsAndLiteralAmpersands() {
        List<SignTextParser.TextSpan> spans = SignTextParser.parse("X&Y&c&n&m&k红字&e黄字");
        assertEquals(3, spans.size());

        assertEquals(new SignTextParser.TextSpan("X&Y", null, false, false, false, false, false), spans.get(0));
        assertEquals(new SignTextParser.TextSpan("红字", 0xFF5555, false, false, true, true, true), spans.get(1));
        assertEquals(new SignTextParser.TextSpan("黄字", 0xFFFF55, false, false, false, false, false), spans.get(2));
    }

    @Test
    void parseMergesConsecutiveIdenticalStyleSpans() {
        List<SignTextParser.TextSpan> spans = SignTextParser.parse("&#ffffff&l你&l好");
        assertEquals(1, spans.size());
        assertEquals(new SignTextParser.TextSpan("你好", 0xFFFFFF, true, false, false, false, false), spans.get(0));
    }

    @Test
    void hasFormatCodesDetectsValidCodesOnly() {
        assertFalse(SignTextParser.hasFormatCodes(null));
        assertFalse(SignTextParser.hasFormatCodes("A & B"));
        assertFalse(SignTextParser.hasFormatCodes("AT&T"));
        assertFalse(SignTextParser.hasFormatCodes("&#12345"));
        assertTrue(SignTextParser.hasFormatCodes("&#eeaa6b"));
        assertTrue(SignTextParser.hasFormatCodes("你好&l"));
        assertTrue(SignTextParser.hasFormatCodes("&B"));
        assertTrue(SignTextParser.hasFormatCodes("&R"));
    }
}
