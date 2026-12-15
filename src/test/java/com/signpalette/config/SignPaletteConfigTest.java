package com.signpalette.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SignPaletteConfigTest {

    @Test
    void loadCreatesDefaultWhenMissingAndPersistsChanges(@TempDir Path tempDir) {
        Path file = tempDir.resolve("signpalette.json");
        SignPaletteConfig cfg = SignPaletteConfig.load(file);

        assertTrue(Files.exists(file));
        assertFalse(cfg.isUppercaseHex());
        assertTrue(cfg.isLivePreviewBar());
        assertTrue(cfg.isDragUpdatesExistingColor());
        assertTrue(cfg.isSmartStyleOrder());
        assertTrue(cfg.isIgnoreFormatCodesInLineWidth());
        assertFalse(cfg.isPanelCollapsed());
        assertFalse(cfg.isRememberFormat());
        assertEquals("ff6b6b", cfg.getGradientStartColor());
        assertEquals("4ecdc4", cfg.getGradientEndColor());
        assertEquals(List.of("eeaa6b", "ff6b6b", "54a0ff"), cfg.getRecentColors());

        cfg.setUppercaseHex(true);
        cfg.setPanelCollapsed(true);
        cfg.setRememberFormat(true);
        cfg.setGradientStartColor("#112233");
        cfg.setGradientEndColor("&#AABBCC");
        assertTrue(cfg.recordRecentColor("#AABBCC"));
        cfg.save();

        SignPaletteConfig reloaded = SignPaletteConfig.load(file);
        assertTrue(reloaded.isUppercaseHex());
        assertTrue(reloaded.isPanelCollapsed());
        assertTrue(reloaded.isRememberFormat());
        assertEquals("112233", reloaded.getGradientStartColor());
        assertEquals("aabbcc", reloaded.getGradientEndColor());
        assertEquals(List.of("aabbcc", "eeaa6b", "ff6b6b", "54a0ff"), reloaded.getRecentColors());
    }

    @Test
    void corruptedJsonFallsBackSafelyToDefaults(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("signpalette.json");
        Files.writeString(file, "{not valid json!!!", StandardCharsets.UTF_8);

        SignPaletteConfig cfg = SignPaletteConfig.load(file);
        assertTrue(cfg.isLivePreviewBar());
        assertEquals(List.of("eeaa6b", "ff6b6b", "54a0ff"), cfg.getRecentColors());
    }

    @Test
    void recentColorsLruDeduplicatesAndCapsAtEight() {
        SignPaletteConfig cfg = SignPaletteConfig.createDefault(null);
        // Repeating current head is a no-op
        assertFalse(cfg.recordRecentColor("EEAA6B"));
        // Invalid value ignored
        assertFalse(cfg.recordRecentColor("xyz"));

        // Moving an existing item to front
        assertTrue(cfg.recordRecentColor("54a0ff"));
        assertEquals(List.of("54a0ff", "eeaa6b", "ff6b6b"), cfg.getRecentColors());

        // Fill past cap of 8
        for (int i = 0; i < 10; i++) {
            cfg.recordRecentColor(String.format("00000%x", i));
        }
        assertEquals(SignPaletteConfig.MAX_RECENT_COLORS, cfg.getRecentColors().size());
        assertEquals("000009", cfg.getRecentColors().getFirst());
        assertEquals("000002", cfg.getRecentColors().getLast());
    }

    @Test
    void saveAsyncDebouncesBurstAndSkipsWhenNotDirty(@TempDir Path tempDir) {
        Path file = tempDir.resolve("signpalette.json");
        SignPaletteConfig cfg = SignPaletteConfig.load(file);
        cfg.setDebounceDelayMs(80L);

        // Clean config performs zero async writes
        assertFalse(cfg.isDirty());
        cfg.saveAsync();
        cfg.flushAsyncIfDirty();
        cfg.flushSync();
        assertEquals(0, cfg.getAsyncWriteCount());

        // Setting the same value does not mark dirty
        cfg.setPanelCollapsed(false);
        assertFalse(cfg.isDirty());

        // Rapid burst of edits coalesces into a single background write when flushed
        cfg.setPanelCollapsed(true);
        cfg.saveAsync();
        cfg.setGradientStartColor("123456");
        cfg.saveAsync();
        cfg.setGradientEndColor("abcdef");
        cfg.recordRecentColor("fedcba");
        cfg.saveAsync();
        assertTrue(cfg.isDirty());

        cfg.flushAsyncIfDirty();
        cfg.flushSync();
        assertFalse(cfg.isDirty());
        assertEquals(1, cfg.getAsyncWriteCount());

        SignPaletteConfig reloaded = SignPaletteConfig.load(file);
        assertTrue(reloaded.isPanelCollapsed());
        assertEquals("123456", reloaded.getGradientStartColor());
        assertEquals("abcdef", reloaded.getGradientEndColor());
        assertEquals("fedcba", reloaded.getRecentColors().getFirst());
    }
}
