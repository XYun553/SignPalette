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
        assertEquals("ff6b6b", cfg.getGradientStartColor());
        assertEquals("4ecdc4", cfg.getGradientEndColor());
        assertEquals(List.of("eeaa6b", "ff6b6b", "54a0ff"), cfg.getRecentColors());

        cfg.setUppercaseHex(true);
        cfg.setPanelCollapsed(true);
        cfg.setGradientStartColor("#112233");
        cfg.setGradientEndColor("&#AABBCC");
        assertTrue(cfg.recordRecentColor("#AABBCC"));
        cfg.save();

        SignPaletteConfig reloaded = SignPaletteConfig.load(file);
        assertTrue(reloaded.isUppercaseHex());
        assertTrue(reloaded.isPanelCollapsed());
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
}
