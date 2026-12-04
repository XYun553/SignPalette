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
 */
public final class PresetColorGrid {

    private static final int COLS = 4;
    private static final int ROWS = 4;

    public record PresetColor(String translationKey, String hexLower, int rgb) {
        private static PresetColor of(String key, String hex) {
            String lower = hex.toLowerCase(Locale.ROOT);
            return new PresetColor("signpalette.color." + key, lower, Integer.parseInt(lower, 16));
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
            for (int i = 0; i < PRESETS.size(); i++) {
                PaletteLayout.Rect cell = computeGridCell(grid, COLS, ROWS, layout.presetGap(), i % COLS, i / COLS);
                if (cell.contains(mouseX, mouseY)) {
                    pressedPresetIndex = i;
                    onColorPicked.accept(PRESETS.get(i).hexLower());
                    return true;
                }
            }
        }

        if (layout.showRecentRow()) {
            PaletteLayout.Rect recentRect = layout.recentRow();
            if (recentRect.contains(mouseX, mouseY)) {
                int count = Math.min(recentColors.size(), SignPaletteConfig.MAX_RECENT_COLORS);
                for (int i = 0; i < count; i++) {
                    PaletteLayout.Rect slot = computeGridCell(
                            recentRect,
                            SignPaletteConfig.MAX_RECENT_COLORS,
                            1,
                            layout.recentGap(),
                            i,
                            0
                    );
                    if (slot.contains(mouseX, mouseY)) {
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
            graphics.text(
                    font,
                    Component.translatable("signpalette.section.presets"),
                    layout.presetGrid().x(),
                    layout.presetLabelY(),
                    0x8EFFFFFF,
                    false
            );
            if (layout.showRecentRow()) {
                graphics.text(
                        font,
                        Component.translatable("signpalette.section.recent"),
                        layout.recentRow().x(),
                        layout.recentLabelY(),
                        0x8EFFFFFF,
                        false
                );
            }
        }

        // 4x4 Preset color grid
        PaletteLayout.Rect grid = layout.presetGrid();
        int presetRadius = layout.isCompact() ? GlassRenderer.RADIUS_RECENT : GlassRenderer.RADIUS_SWATCH;
        for (int i = 0; i < PRESETS.size(); i++) {
            PresetColor preset = PRESETS.get(i);
            PaletteLayout.Rect cell = computeGridCell(grid, COLS, ROWS, layout.presetGap(), i % COLS, i / COLS);
            boolean hovered = cell.contains(mouseX, mouseY);
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }

            presetHover[i] = GlassRenderer.approach(presetHover[i], hovered ? 1.0f : 0.0f, dtSeconds, 0.04f);
            presetPress[i] = GlassRenderer.approach(presetPress[i], pressedPresetIndex == i ? 1.0f : 0.0f, dtSeconds, 0.03f);

            boolean selected = preset.hexLower().equalsIgnoreCase(activeHexLower);
            glass.drawSwatch(graphics, cell, presetRadius, preset.rgb(), presetHover[i], presetPress[i], selected);

            if (hovered) {
                String code = ColorUtils.formatColorCode(preset.hexLower(), uppercaseHex);
                Component name = Component.translatable(preset.translationKey());
                Component styledCode = Component.literal(code).withStyle(Style.EMPTY.withColor(readableTooltipRgb(preset.rgb())));
                graphics.setTooltipForNextFrame(
                        font,
                        Component.translatable("signpalette.tooltip.preset_color", name, styledCode),
                        mouseX,
                        mouseY
                );
            }
        }

        if (!layout.showRecentRow()) {
            return;
        }

        // 8-slot recent colors row
        PaletteLayout.Rect recentRect = layout.recentRow();
        int recentRadius = Math.min(GlassRenderer.RADIUS_RECENT, Math.max(2, recentRect.height() / 3));
        for (int i = 0; i < SignPaletteConfig.MAX_RECENT_COLORS; i++) {
            PaletteLayout.Rect slot = computeGridCell(
                    recentRect,
                    SignPaletteConfig.MAX_RECENT_COLORS,
                    1,
                    layout.recentGap(),
                    i,
                    0
            );
            if (i < recentColors.size()) {
                String hex = recentColors.get(i);
                int rgb = ColorUtils.hexToRgb(hex);
                boolean hovered = slot.contains(mouseX, mouseY);
                if (hovered) {
                    graphics.requestCursor(CursorTypes.POINTING_HAND);
                }

                recentHover[i] = GlassRenderer.approach(recentHover[i], hovered ? 1.0f : 0.0f, dtSeconds, 0.04f);
                recentPress[i] = GlassRenderer.approach(recentPress[i], pressedRecentIndex == i ? 1.0f : 0.0f, dtSeconds, 0.03f);

                boolean selected = hex.equalsIgnoreCase(activeHexLower);
                glass.drawSwatch(graphics, slot, recentRadius, rgb, recentHover[i], recentPress[i], selected);

                if (hovered) {
                    String code = ColorUtils.formatColorCode(hex, uppercaseHex);
                    Component label = findPresetName(hex);
                    Component styledCode = Component.literal(code).withStyle(Style.EMPTY.withColor(readableTooltipRgb(rgb)));
                    Component tooltip = label != null
                            ? Component.translatable("signpalette.tooltip.recent_named_color", label, styledCode)
                            : Component.translatable("signpalette.tooltip.recent_color", styledCode);
                    graphics.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
                }
            } else {
                recentHover[i] = 0.0f;
                recentPress[i] = 0.0f;
                glass.drawRoundedCard(graphics, slot, recentRadius, 0x0BFFFFFF, 0x16FFFFFF);
            }
        }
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
            return Component.translatable("signpalette.color.warm_apricot");
        }
        if ("4ecdc4".equalsIgnoreCase(hexLower)) {
            return Component.translatable("signpalette.color.mint_cyan");
        }
        for (PresetColor preset : PRESETS) {
            if (preset.hexLower().equalsIgnoreCase(hexLower)) {
                return Component.translatable(preset.translationKey());
            }
        }
        return null;
    }

    private static PaletteLayout.Rect computeGridCell(
            PaletteLayout.Rect bounds,
            int cols,
            int rows,
            int gap,
            int col,
            int row
    ) {
        int totalGapX = gap * (cols - 1);
        int totalGapY = gap * (rows - 1);
        int usableW = Math.max(cols, bounds.width() - totalGapX);
        int usableH = Math.max(rows, bounds.height() - totalGapY);

        int x0 = bounds.x() + (usableW * col) / cols + col * gap;
        int x1 = bounds.x() + (usableW * (col + 1)) / cols + col * gap;
        int y0 = bounds.y() + (usableH * row) / rows + row * gap;
        int y1 = bounds.y() + (usableH * (row + 1)) / rows + row * gap;
        return new PaletteLayout.Rect(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
    }
}
