package com.signpalette.logic;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PreviewLineCacheTest {

    @Test
    void unchangedTextNeverTriggersReparseOrRebuild() {
        PreviewLineCache<String> cache = new PreviewLineCache<>();
        AtomicInteger buildCount = new AtomicInteger();

        String raw = "&#ff6b6b&l你好世界";
        PreviewLineCache.Entry<String> first = cache.getOrParse(0, raw, spans -> {
            buildCount.incrementAndGet();
            return "spans:" + spans.size();
        });
        assertFalse(first.isEmpty());
        assertEquals("spans:1", first.value());
        assertEquals(1, cache.getParseCount());
        assertEquals(1, buildCount.get());

        // 200 steady frames with same reference
        for (int i = 0; i < 200; i++) {
            PreviewLineCache.Entry<String> hit = cache.getOrParse(0, raw, spans -> {
                buildCount.incrementAndGet();
                return "unexpected";
            });
            assertSame(first, hit);
        }
        // Distinct String instance with identical content also hits cache
        String equalCopy = new String(raw);
        PreviewLineCache.Entry<String> copyHit = cache.getOrParse(0, equalCopy, spans -> {
            buildCount.incrementAndGet();
            return "unexpected";
        });
        assertSame(first, copyHit);
        assertEquals(1, cache.getParseCount());
        assertEquals(1, buildCount.get());
    }

    @Test
    void editingOneLinePreservesOtherCachedLinesAndInvalidateForcesReparse() {
        PreviewLineCache<Integer> cache = new PreviewLineCache<>();
        cache.getOrParse(0, "&#eeaa6b第一行", java.util.List::size);
        cache.getOrParse(1, "&#4ecdc4第二行", java.util.List::size);
        cache.getOrParse(2, "", java.util.List::size);
        cache.getOrParse(3, null, java.util.List::size);
        assertEquals(4, cache.getParseCount());
        int revBefore = cache.getRevision();

        // Switching across lines without edits causes zero reparses
        assertEquals(1, cache.getOrParse(0, "&#eeaa6b第一行", java.util.List::size).value());
        assertTrue(cache.getOrParse(2, "", java.util.List::size).isEmpty());
        assertNull(cache.getOrParse(3, "", java.util.List::size).value());
        assertEquals(4, cache.getParseCount());
        assertEquals(revBefore, cache.getRevision());

        // Edit line 1 only -> exactly 1 new parse
        cache.getOrParse(1, "&#ff0000A&#00ff00B", java.util.List::size);
        assertEquals(5, cache.getParseCount());
        assertEquals(2, cache.getOrParse(1, "&#ff0000A&#00ff00B", java.util.List::size).value());
        assertEquals(1, cache.getOrParse(0, "&#eeaa6b第一行", java.util.List::size).value());
        assertEquals(5, cache.getParseCount());
        assertTrue(cache.getRevision() > revBefore);

        // Invalidate forces reparse on next access
        cache.invalidate();
        cache.getOrParse(0, "&#eeaa6b第一行", java.util.List::size);
        assertEquals(6, cache.getParseCount());
    }

    @Test
    void fastHexHelpersMatchStandardFormattingAndParsing() {
        assertEquals("000000", ColorUtils.rgbToHex(0x000000, false));
        assertEquals("000a5f", ColorUtils.rgbToHex(0xFF000A5F, false));
        assertEquals("EEAA6B", ColorUtils.rgbToHex(0xEEAA6B, true));
        assertEquals("FFFFFF", ColorUtils.rgbToHex(0xFFFFFFFF, true));
        assertEquals(0xEEAA6B, ColorUtils.parseHex6At("xx&#eeAa6b!!", 4));
        assertEquals(0x00FF42, ColorUtils.parseHex6At("00ff42", 0));
    }
}
