package com.signpalette.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.GradientEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Client configuration persisted as UTF-8 JSON at {@code config/signpalette.json}.
 * Corrupted or partial files safely fall back to default values without crashing the game.
 */
public final class SignPaletteConfig {

    public static final String FILE_NAME = "signpalette.json";
    public static final int MAX_RECENT_COLORS = 8;
    public static final String DEFAULT_PRIMARY_HEX = "eeaa6b";

    private static final List<String> DEFAULT_RECENT_COLORS = List.of("eeaa6b", "ff6b6b", "54a0ff");
    private static final Logger LOGGER = LoggerFactory.getLogger("SignPalette");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private boolean uppercaseHex = false;
    private boolean livePreviewBar = true;
    private boolean dragUpdatesExistingColor = true;
    private boolean smartStyleOrder = true;
    private boolean ignoreFormatCodesInLineWidth = true;
    private boolean panelCollapsed = false;
    private String gradientStartColor = GradientEngine.DEFAULT_START_HEX;
    private String gradientEndColor = GradientEngine.DEFAULT_END_HEX;
    private List<String> recentColors = new ArrayList<>(DEFAULT_RECENT_COLORS);

    private transient Path backingPath;

    public SignPaletteConfig() {
    }

    /**
     * Creates a fresh default configuration bound to the given path (may be null for in-memory use).
     */
    public static SignPaletteConfig createDefault(Path path) {
        SignPaletteConfig config = new SignPaletteConfig();
        config.backingPath = path;
        return config;
    }

    /**
     * Loads configuration from {@code path}, creating defaults when missing, or falling back safely on error.
     */
    public static SignPaletteConfig load(Path path) {
        if (path == null) {
            return createDefault(null);
        }
        if (!Files.exists(path)) {
            SignPaletteConfig defaults = createDefault(path);
            defaults.save();
            return defaults;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            RawConfig raw = GSON.fromJson(reader, RawConfig.class);
            if (raw == null) {
                LOGGER.warn("SignPalette config at {} was empty; falling back to defaults.", path);
                return createDefault(path);
            }
            SignPaletteConfig config = createDefault(path);
            if (raw.uppercaseHex != null) {
                config.uppercaseHex = raw.uppercaseHex;
            }
            if (raw.livePreviewBar != null) {
                config.livePreviewBar = raw.livePreviewBar;
            }
            if (raw.dragUpdatesExistingColor != null) {
                config.dragUpdatesExistingColor = raw.dragUpdatesExistingColor;
            }
            if (raw.smartStyleOrder != null) {
                config.smartStyleOrder = raw.smartStyleOrder;
            }
            if (raw.ignoreFormatCodesInLineWidth != null) {
                config.ignoreFormatCodesInLineWidth = raw.ignoreFormatCodesInLineWidth;
            }
            if (raw.panelCollapsed != null) {
                config.panelCollapsed = raw.panelCollapsed;
            }
            if (raw.gradientStartColor != null) {
                ColorUtils.normalizeHex(raw.gradientStartColor, false)
                        .ifPresent(hex -> config.gradientStartColor = hex);
            }
            if (raw.gradientEndColor != null) {
                ColorUtils.normalizeHex(raw.gradientEndColor, false)
                        .ifPresent(hex -> config.gradientEndColor = hex);
            }
            if (raw.recentColors != null) {
                config.recentColors = sanitizeRecentColors(raw.recentColors);
            }
            return config;
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Failed to read SignPalette config at {}; falling back to defaults.", path, ex);
            return createDefault(path);
        }
    }

    /**
     * Persists this configuration to its backing file if present. I/O failures are logged as warnings.
     */
    public void save() {
        if (backingPath == null) {
            return;
        }
        saveTo(backingPath);
    }

    /**
     * Persists this configuration to {@code targetPath} using UTF-8 encoding.
     */
    public void saveTo(Path targetPath) {
        if (targetPath == null) {
            return;
        }
        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            RawConfig raw = new RawConfig();
            raw.uppercaseHex = this.uppercaseHex;
            raw.livePreviewBar = this.livePreviewBar;
            raw.dragUpdatesExistingColor = this.dragUpdatesExistingColor;
            raw.smartStyleOrder = this.smartStyleOrder;
            raw.ignoreFormatCodesInLineWidth = this.ignoreFormatCodesInLineWidth;
            raw.panelCollapsed = this.panelCollapsed;
            raw.gradientStartColor = this.gradientStartColor;
            raw.gradientEndColor = this.gradientEndColor;
            raw.recentColors = new ArrayList<>(this.recentColors);

            Path temp = targetPath.resolveSibling(targetPath.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(raw, writer);
            }
            try {
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            LOGGER.warn("Failed to save SignPalette config to {}.", targetPath, ex);
        }
    }

    /**
     * Records a hex color at the front of the LRU recent-colors list (deduplicated, capped at {@value #MAX_RECENT_COLORS}).
     *
     * @return {@code true} if the list changed
     */
    public boolean recordRecentColor(String rawHex) {
        Optional<String> normalizedOpt = ColorUtils.normalizeHex(rawHex, false);
        if (normalizedOpt.isEmpty()) {
            return false;
        }
        String normalized = normalizedOpt.get();
        if (!recentColors.isEmpty() && recentColors.getFirst().equals(normalized)) {
            return false;
        }
        recentColors.remove(normalized);
        recentColors.addFirst(normalized);
        while (recentColors.size() > MAX_RECENT_COLORS) {
            recentColors.removeLast();
        }
        return true;
    }

    /**
     * Returns the most recently used valid hex color, or {@value #DEFAULT_PRIMARY_HEX} if empty.
     */
    public String getInitialHex() {
        return recentColors.isEmpty() ? DEFAULT_PRIMARY_HEX : recentColors.getFirst();
    }

    public boolean isUppercaseHex() {
        return uppercaseHex;
    }

    public void setUppercaseHex(boolean uppercaseHex) {
        this.uppercaseHex = uppercaseHex;
    }

    public boolean isLivePreviewBar() {
        return livePreviewBar;
    }

    public void setLivePreviewBar(boolean livePreviewBar) {
        this.livePreviewBar = livePreviewBar;
    }

    public boolean isDragUpdatesExistingColor() {
        return dragUpdatesExistingColor;
    }

    public void setDragUpdatesExistingColor(boolean dragUpdatesExistingColor) {
        this.dragUpdatesExistingColor = dragUpdatesExistingColor;
    }

    public boolean isSmartStyleOrder() {
        return smartStyleOrder;
    }

    public void setSmartStyleOrder(boolean smartStyleOrder) {
        this.smartStyleOrder = smartStyleOrder;
    }

    public boolean isIgnoreFormatCodesInLineWidth() {
        return ignoreFormatCodesInLineWidth;
    }

    public void setIgnoreFormatCodesInLineWidth(boolean ignoreFormatCodesInLineWidth) {
        this.ignoreFormatCodesInLineWidth = ignoreFormatCodesInLineWidth;
    }

    public boolean isPanelCollapsed() {
        return panelCollapsed;
    }

    public void setPanelCollapsed(boolean panelCollapsed) {
        this.panelCollapsed = panelCollapsed;
    }

    public String getGradientStartColor() {
        return gradientStartColor;
    }

    public void setGradientStartColor(String rawHex) {
        ColorUtils.normalizeHex(rawHex, false).ifPresent(hex -> this.gradientStartColor = hex);
    }

    public String getGradientEndColor() {
        return gradientEndColor;
    }

    public void setGradientEndColor(String rawHex) {
        ColorUtils.normalizeHex(rawHex, false).ifPresent(hex -> this.gradientEndColor = hex);
    }

    public List<String> getRecentColors() {
        return Collections.unmodifiableList(recentColors);
    }

    private static List<String> sanitizeRecentColors(List<String> input) {
        List<String> result = new ArrayList<>(MAX_RECENT_COLORS);
        for (String entry : input) {
            Optional<String> normalized = ColorUtils.normalizeHex(entry, false);
            if (normalized.isPresent() && !result.contains(normalized.get())) {
                result.add(normalized.get());
                if (result.size() >= MAX_RECENT_COLORS) {
                    break;
                }
            }
        }
        return result;
    }

    private static final class RawConfig {
        Boolean uppercaseHex;
        Boolean livePreviewBar;
        Boolean dragUpdatesExistingColor;
        Boolean smartStyleOrder;
        Boolean ignoreFormatCodesInLineWidth;
        Boolean panelCollapsed;
        String gradientStartColor;
        String gradientEndColor;
        List<String> recentColors;
    }
}
