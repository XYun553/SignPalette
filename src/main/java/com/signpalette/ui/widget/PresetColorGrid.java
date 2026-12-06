package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.config.SignPaletteConfig;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 4x4 curated preset color grid paired with an optional single-row 8-slot LRU recent-colors bar.
 * Computes cell geometry with primitive ints and caches recent RGB values + static labels/tooltips
 * for zero steady-state allocations per render frame.
 */
public final class PresetColorGrid {

    private static final int COLS = 4;
    private static final int ROWS = 4;

    private static final Component SECTION_PRESETS = Component.translatable("signpalette.section.presets");
    private static final Component SECTION_RECENT = Component.translatable("signpalette.section.recent");
    private static final Component NAME_WARM_APRICOT = Component.translatable("signpalette.color.warm_apricot");
    private static final Component NAME_MINT_CYAN = Component.translatable("signpalette.color.mint_cyan");

    public record PresetColor(String translationKey, Component displayName, String hexLower, int rgb) {
        private static PresetColor of(String key, String hex) {
            String lower = hex.toLowerCase(Locale.ROOT);
            String fullKey = "signpalette.color." + key;
            return new PresetColor(fullKey, Component.translatable(fullKey), lower, Integer.parseInt(lower, 16));
        }
    }

    /**
     * 16 curated high-frequency preset colors matching SPEC.md §3.2.4.
     */
    public static final List<PresetColor> PRESETS = List.of(
            // Row 1
            PresetColor.of("ink_black", "1c1c1e"),
            PresetColor.of("emerald_green", "2ecc71"),
            PresetColor.of("vermilion_red", "e74c3c"),
            PresetColor.of("amber_orange", "f39c12"),
            // Row 2
            PresetColor.of("dark_gray", "57606f"),
            PresetColor.of("neon_green", "55ff55"),
            PresetColor.of("coral_pink", "ff6b6b"),
            PresetColor.of("bright_lemon", "ffd32a"),
            // Row 3
            PresetColor.of("cobalt_blue", "3742fa"),
            PresetColor.of("teal_jade", "1abc9c"),
            PresetColor.of("royal_purple", "9b59b6"),
            PresetColor.of("silver_gray", "a4b0be"),
            // Row 4
            PresetColor.of("sky_blue", "54a0ff"),
            PresetColor.of("ice_blue", "48dbfb"),
            PresetColor.of("sakura_pink", "ff9ff3"),
            PresetColor.of("pure_white", "ffffff")
    );

    private final float[] presetHover = new float[PRESETS.size()];
    private final float[] presetPress = new float[PRESETS.size()];
    private final float[] recentHover = new float[SignPaletteConfig.MAX_RECENT_COLORS];
    private final float[] recentPress = new float[SignPaletteConfig.MAX_RECENT_COLORS];

    // Cached parsed RGBs for recent colors to avoid per-frame Optional/normalizeHex allocations
    private final String[] cachedRecentHex = new String[SignPaletteConfig.MAX_RECENT_COLORS];
    private final int[] cachedRecentRgb = new int[SignPaletteConfig.MAX_RECENT_COLORS];

    // Cached hover tooltip
    private boolean cachedTipIsPreset;
    private String cachedTipHex;
    private boolean cachedTipUpper;
    private Component cachedTip;

    private int pressedPresetIndex = -1;
    private int pressedRecentIndex = -1;

    public boolean mouseClicked(
            PaletteLayout layout,
            List<String> recentColors,
            double mouseX,
            double mouseY,
            Consumer<String> onColorPicked
    ) {
        PaletteLayout.Rect grid = layout.presetGrid();
        if (grid.contains(mouseX, mouseY)) {
            int gap = layout.presetGap();
            int usableW = Math.max(COLS, grid.width() - gap * (COLS - 1));
            int usableH = Math.max(ROWS, grid.height() - gap * (ROWS - 1));
            for (int i = 0; i < PRESETS.size(); i++) {
                int col = i % COLS;
                int row = i / COLS;
                int x0 = grid.x() + (usableW * col) / COLS + col * gap;
                int x1 = grid.x() + (usableW * (col + 1)) / COLS + col * gap;
                int y0 = grid.y() + (usableH * row) / ROWS + row * gap;
                int y1 = grid.y() + (usableH * (row + 1)) / ROWS + row * gap;
                if (mouseX >= x0 && mouseX < Math.max(x0 + 1, x1) && mouseY >= y0 && mouseY < Math.max(y0 + 1, y1)) {
                    pressedPresetIndex = i;
                    onColorPicked.accept(PRESETS.get(i).hexLower());
                    return true;
                }
            }
        }

        if (layout.showRecentRow()) {
            PaletteLayout.Rect recentRect = layout.recentRow();
            if (recentRect.contains(mouseX, mouseY)) {
                int cols = SignPaletteConfig.MAX_RECENT_COLORS;
                int gap = layout.recentGap();
                int usableW = Math.max(cols, recentRect.width() - gap * (cols - 1));
                int count = Math.min(recentColors.size(), cols);
                for (int i = 0; i < count; i++) {
                    int x0 = recentRect.x() + (usableW * i) / cols + i * gap;
                    int x1 = recentRect.x() + (usableW * (i + 1)) / cols + i * gap;
                    if (mouseX >= x0 && mouseX < Math.max(x0 + 1, x1)) {
                        pressedRecentIndex = i;
                        onColorPicked.accept(recentColors.get(i));
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public void mouseReleased() {
        pressedPresetIndex = -1;
        pressedRecentIndex = -1;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout layout,
            List<String> recentColors,
            String activeHexLower,
            boolean uppercaseHex,
            int mouseX,
            int mouseY,
            float dtSeconds
    ) {
        if (layout.showSectionLabels()) {
            graphics.text(font, SECTION_PRESETS, layout.presetGrid().x(), layout.presetLabelY(), 0x8EFFFFFF, false);
            if (layout.showRecentRow()) {
                graphics.text(font, SECTION_RECENT, layout.recentRow().x(), layout.recentLabelY(), 0x8EFFFFFF, false);
            }
        }

        // 4x4 Preset color grid (primitive coordinates — zero Rect allocations)
        PaletteLayout.Rect grid = layout.presetGrid();
        int presetGap = layout.presetGap();
        int presetUsableW = Math.max(COLS, grid.width() - presetGap * (COLS - 1));
        int presetUsableH = Math.max(ROWS, grid.height() - presetGap * (ROWS - 1));
        int presetRadius = layout.isCompact() ? GlassRenderer.RADIUS_RECENT : GlassRenderer.RADIUS_SWATCH;

        for (int i = 0; i < PRESETS.size(); i++) {
            PresetColor preset = PRESETS.get(i);
            int col = i & 3;
            int row = i >>> 2;
            int x0 = grid.x() + (presetUsableW * col) / COLS + col * presetGap;
            int cw = Math.max(1, grid.x() + (presetUsableW * (col + 1)) / COLS + col * presetGap - x0);
            int y0 = grid.y() + (presetUsableH * row) / ROWS + row * presetGap;
            int ch = Math.max(1, grid.y() + (presetUsableH * (row + 1)) / ROWS + row * presetGap - y0);

            boolean hovered = mouseX >= x0 && mouseX < x0 + cw && mouseY >= y0 && mouseY < y0 + ch;
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }

            presetHover[i] = GlassRenderer.approach(presetHover[i], hovered ? 1.0f : 0.0f, dtSeconds, 0.04f);
            presetPress[i] = GlassRenderer.approach(presetPress[i], pressedPresetIndex == i ? 1.0f : 0.0f, dtSeconds, 0.03f);

            boolean selected = preset.hexLower().equals(activeHexLower);
            glass.drawSwatch(graphics, x0, y0, cw, ch, presetRadius, preset.rgb(), presetHover[i], presetPress[i], selected);

            if (hovered) {
                graphics.setTooltipForNextFrame(font, getOrBuildPresetTooltip(preset, uppercaseHex), mouseX, mouseY);
            }
        }

        if (!layout.showRecentRow()) {
            return;
        }

        // 8-slot recent colors row (primitive coordinates + cached parsed RGBs)
        PaletteLayout.Rect recentRect = layout.recentRow();
        int cols = SignPaletteConfig.MAX_RECENT_COLORS;
        int recentGap = layout.recentGap();
        int recentUsableW = Math.max(cols, recentRect.width() - recentGap * (cols - 1));
        int ry = recentRect.y();
        int rh = Math.max(1, recentRect.height());
        int recentRadius = GlassRenderer.RADIUS_RECENT;
        int recentSize = recentColors.size();

        for (int i = 0; i < cols; i++) {
            int x0 = recentRect.x() + (recentUsableW * i) / cols + i * recentGap;
            int cw = Math.max(1, recentRect.x() + (recentUsableW * (i + 1)) / cols + i * recentGap - x0);
            if (i < recentSize) {
                String hex = recentColors.get(i);
                int rgb = resolveRecentRgb(i, hex);
                boolean hovered = mouseX >= x0 && mouseX < x0 + cw && mouseY >= ry && mouseY < ry + rh;
                if (hovered) {
                    graphics.requestCursor(CursorTypes.POINTING_HAND);
                }

                recentHover[i] = GlassRenderer.approach(recentHover[i], hovered ? 1.0f : 0.0f, dtSeconds, 0.04f);
                recentPress[i] = GlassRenderer.approach(recentPress[i], pressedRecentIndex == i ? 1.0f : 0.0f, dtSeconds, 0.03f);

                boolean selected = hex.equals(activeHexLower);
                glass.drawSwatch(graphics, x0, ry, cw, rh, recentRadius, rgb, recentHover[i], recentPress[i], selected);

                if (hovered) {
                    graphics.setTooltipForNextFrame(font, getOrBuildRecentTooltip(hex, rgb, uppercaseHex), mouseX, mouseY);
                }
            } else {
                recentHover[i] = 0.0f;
                recentPress[i] = 0.0f;
                cachedRecentHex[i] = null;
                glass.drawRoundedCard(graphics, x0, ry, cw, rh, recentRadius, 0x0BFFFFFF, 0x16FFFFFF);
            }
        }
    }

    private int resolveRecentRgb(int slot, String hex) {
        String prev = cachedRecentHex[slot];
        if (prev == hex || (prev != null && prev.equals(hex))) {
            cachedRecentHex[slot] = hex;
            return cachedRecentRgb[slot];
        }
        int parsed = hex.length() == 6 && ColorUtils.isValidHex6(hex)
                ? ColorUtils.parseHex6At(hex, 0)
                : ColorUtils.hexToRgb(hex);
        cachedRecentHex[slot] = hex;
        cachedRecentRgb[slot] = parsed;
        return parsed;
    }

    private Component getOrBuildPresetTooltip(PresetColor preset, boolean uppercaseHex) {
        if (cachedTip != null && cachedTipIsPreset && cachedTipUpper == uppercaseHex && preset.hexLower().equals(cachedTipHex)) {
            return cachedTip;
        }
        String code = "&#" + ColorUtils.rgbToHex(preset.rgb(), uppercaseHex);
        Component styledCode = Component.literal(code).withStyle(Style.EMPTY.withColor(readableTooltipRgb(preset.rgb())));
        cachedTip = Component.translatable("signpalette.tooltip.preset_color", preset.displayName(), styledCode);
        cachedTipIsPreset = true;
        cachedTipHex = preset.hexLower();
        cachedTipUpper = uppercaseHex;
        return cachedTip;
    }

    private Component getOrBuildRecentTooltip(String hex, int rgb, boolean uppercaseHex) {
        if (cachedTip != null && !cachedTipIsPreset && cachedTipUpper == uppercaseHex && hex.equals(cachedTipHex)) {
            return cachedTip;
        }
        String code = "&#" + ColorUtils.rgbToHex(rgb, uppercaseHex);
        Component label = findPresetName(hex);
        Component styledCode = Component.literal(code).withStyle(Style.EMPTY.withColor(readableTooltipRgb(rgb)));
        cachedTip = label != null
                ? Component.translatable("signpalette.tooltip.recent_named_color", label, styledCode)
                : Component.translatable("signpalette.tooltip.recent_color", styledCode);
        cachedTipIsPreset = false;
        cachedTipHex = hex;
        cachedTipUpper = uppercaseHex;
        return cachedTip;
    }

    /**
     * Lifts very dark colors toward soft light gray so hex codes stay legible on dark tooltips.
     */
    public static int readableTooltipRgb(int rgb) {
        if (ColorUtils.relativeLuminance(rgb) >= 0.25) {
            return rgb & 0x00FFFFFF;
        }
        return ColorUtils.lerpArgb(0xFF000000 | (rgb & 0x00FFFFFF), 0xFFD0D5DD, 0.62f) & 0x00FFFFFF;
    }

    private static Component findPresetName(String hexLower) {
        if ("eeaa6b".equalsIgnoreCase(hexLower)) {
            return NAME_WARM_APRICOT;
        }
        if ("4ecdc4".equalsIgnoreCase(hexLower)) {
            return NAME_MINT_CYAN;
        }
        for (int i = 0; i < PRESETS.size(); i++) {
            PresetColor preset = PRESETS.get(i);
            if (preset.hexLower().equalsIgnoreCase(hexLower)) {
                return preset.displayName();
            }
        }
        return null;
    }
}
