package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.SignTextParser;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.List;
import java.util.function.Consumer;

/**
 * Right-side frosted glass panel holding pure-Chinese text style buttons with live self-styled previews,
 * plus line-format clearing and panel-collapse shortcuts.
 */
public final class StylePanelWidget {

    public record StyleEntry(char code, String labelKey, String tooltipKey, Style labelStyle, boolean isReset) {
    }

    private static final List<StyleEntry> ENTRIES = List.of(
            new StyleEntry('l', "signpalette.style.bold", "signpalette.tooltip.style.bold",
                    Style.EMPTY.withBold(true), false),
            new StyleEntry('o', "signpalette.style.italic", "signpalette.tooltip.style.italic",
                    Style.EMPTY.withItalic(true), false),
            new StyleEntry('n', "signpalette.style.underline", "signpalette.tooltip.style.underline",
                    Style.EMPTY.withUnderlined(true), false),
            new StyleEntry('m', "signpalette.style.strikethrough", "signpalette.tooltip.style.strikethrough",
                    Style.EMPTY.withStrikethrough(true), false),
            new StyleEntry('k', "signpalette.style.obfuscated", "signpalette.tooltip.style.obfuscated",
                    Style.EMPTY, false),
            new StyleEntry('r', "signpalette.style.reset", "signpalette.tooltip.style.reset",
                    Style.EMPTY, true)
    );

    private final float[] styleHover = new float[ENTRIES.size()];
    private final float[] stylePress = new float[ENTRIES.size()];
    private float clearHover;
    private float clearPress;
    private float collapseHover;
    private float collapsePress;

    private int pressedStyleIndex = -1;
    private boolean clearPressed;
    private boolean collapsePressed;

    public boolean mouseClicked(
            PaletteLayout layout,
            double mouseX,
            double mouseY,
            Consumer<Character> onStyleClicked,
            Runnable onClearLine,
            Runnable onCollapsePanel
    ) {
        PaletteLayout.Rect[] buttons = layout.styleButtons();
        for (int i = 0; i < ENTRIES.size() && i < buttons.length; i++) {
            if (buttons[i].contains(mouseX, mouseY)) {
                pressedStyleIndex = i;
                onStyleClicked.accept(ENTRIES.get(i).code());
                return true;
            }
        }
        if (layout.clearLineButton().contains(mouseX, mouseY)) {
            clearPressed = true;
            onClearLine.run();
            return true;
        }
        if (layout.collapseButton().contains(mouseX, mouseY)) {
            collapsePressed = true;
            onCollapsePanel.run();
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        pressedStyleIndex = -1;
        clearPressed = false;
        collapsePressed = false;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout layout,
            String currentLine,
            int cursorPos,
            int mouseX,
            int mouseY,
            float dtSeconds
    ) {
        PaletteLayout.Rect panel = layout.rightPanel();
        graphics.centeredText(
                font,
                Component.translatable("signpalette.panel.styles"),
                panel.centerX(),
                layout.rightTitleY(),
                0xCCFFFFFF
        );

        ActiveStyles active = computeActiveStylesAtCursor(currentLine, cursorPos);
        PaletteLayout.Rect[] buttons = layout.styleButtons();

        for (int i = 0; i < ENTRIES.size() && i < buttons.length; i++) {
            StyleEntry entry = ENTRIES.get(i);
            PaletteLayout.Rect rect = buttons[i];
            boolean hovered = rect.contains(mouseX, mouseY);
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }

            styleHover[i] = GlassRenderer.approach(styleHover[i], hovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
            stylePress[i] = GlassRenderer.approach(stylePress[i], pressedStyleIndex == i ? 1.0f : 0.0f, dtSeconds, 0.03f);

            boolean isActive = switch (entry.code()) {
                case 'l' -> active.bold();
                case 'o' -> active.italic();
                case 'n' -> active.underlined();
                case 'm' -> active.strikethrough();
                case 'k' -> active.obfuscated();
                default -> false;
            };

            int idleFill = entry.isReset() ? 0x18F28B82 : (isActive ? 0x2FFFFFFF : 0x1AFFFFFF);
            int hoverFill = entry.isReset() ? 0x32F28B82 : (isActive ? 0x42FFFFFF : 0x30FFFFFF);
            int fill = ColorUtils.lerpArgb(idleFill, hoverFill, styleHover[i]);
            fill = ColorUtils.lerpArgb(fill, 0x12000000, stylePress[i] * 0.65f);

            int idleBorder = entry.isReset() ? 0x36F28B82 : (isActive ? 0xD9FFFFFF : 0x22FFFFFF);
            int hoverBorder = entry.isReset() ? 0x7AF28B82 : (isActive ? 0xF2FFFFFF : 0x5CFFFFFF);
            int border = ColorUtils.lerpArgb(idleBorder, hoverBorder, styleHover[i]);

            glass.drawRoundedCard(graphics, rect, GlassRenderer.RADIUS_CONTROL, fill, border);

            // Tiny subtle accent indicator on the left when style is active or reset
            if (isActive && rect.height() >= 12) {
                int dotH = Math.max(4, rect.height() - 8);
                int dotY = rect.y() + (rect.height() - dotH) / 2;
                graphics.fill(rect.x() + 3, dotY, rect.x() + 5, dotY + dotH, 0xE6FFFFFF);
            } else if (entry.isReset() && rect.height() >= 12) {
                int dotY = rect.centerY() - 1;
                graphics.fill(rect.x() + 4, dotY, rect.x() + 6, dotY + 2, 0xCCF29A8E);
            }

            Component label = Component.translatable(entry.labelKey()).withStyle(entry.labelStyle());
            int textColor = entry.isReset() ? 0xFFF7CDC6 : 0xF2FFFFFF;
            int textY = rect.y() + (rect.height() - font.lineHeight) / 2 + 1;
            graphics.centeredText(font, label, rect.centerX(), textY, textColor);

            if (hovered) {
                graphics.setTooltipForNextFrame(font, Component.translatable(entry.tooltipKey()), mouseX, mouseY);
            }
        }

        // Hairline separator
        int divPad = layout.isCompact() ? 7 : 10;
        glass.drawHairlineDivider(graphics, panel.x() + divPad, layout.rightDividerY(), panel.width() - divPad * 2, 0x28);

        // Clear current line formatting button
        boolean hasCodes = SignTextParser.hasFormatCodes(currentLine);
        PaletteLayout.Rect clearRect = layout.clearLineButton();
        boolean clearHovered = clearRect.contains(mouseX, mouseY);
        if (clearHovered) {
            graphics.requestCursor(hasCodes ? CursorTypes.POINTING_HAND : CursorTypes.ARROW);
        }
        clearHover = GlassRenderer.approach(clearHover, (clearHovered && hasCodes) ? 1.0f : 0.0f, dtSeconds, 0.042f);
        clearPress = GlassRenderer.approach(clearPress, clearPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);

        int clearFill = ColorUtils.lerpArgb(hasCodes ? 0x1AFFFFFF : 0x0EFFFFFF, 0x30FF9F89, clearHover);
        clearFill = ColorUtils.lerpArgb(clearFill, 0x12000000, clearPress * 0.6f);
        int clearBorder = ColorUtils.lerpArgb(hasCodes ? 0x26FFFFFF : 0x16FFFFFF, 0x6BFFB3A1, clearHover);
        glass.drawRoundedCard(graphics, clearRect, GlassRenderer.RADIUS_CONTROL, clearFill, clearBorder);

        Component clearLabel = Component.translatable("signpalette.button.clear_line");
        int clearTextY = clearRect.y() + (clearRect.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, clearLabel, clearRect.centerX(), clearTextY, hasCodes ? 0xEBFFFFFF : 0x6BFFFFFF);
        if (clearHovered) {
            Component tip = Component.translatable(
                    hasCodes ? "signpalette.tooltip.clear_line" : "signpalette.tooltip.clear_line_empty"
            );
            graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY);
        }

        // Hide panel button
        PaletteLayout.Rect hideRect = layout.collapseButton();
        boolean hideHovered = hideRect.contains(mouseX, mouseY);
        if (hideHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        collapseHover = GlassRenderer.approach(collapseHover, hideHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        collapsePress = GlassRenderer.approach(collapsePress, collapsePressed ? 1.0f : 0.0f, dtSeconds, 0.03f);

        int hideFill = ColorUtils.lerpArgb(0x14FFFFFF, 0x2AFFFFFF, collapseHover);
        hideFill = ColorUtils.lerpArgb(hideFill, 0x12000000, collapsePress * 0.6f);
        int hideBorder = ColorUtils.lerpArgb(0x1EFFFFFF, 0x52FFFFFF, collapseHover);
        glass.drawRoundedCard(graphics, hideRect, GlassRenderer.RADIUS_CONTROL, hideFill, hideBorder);

        Component hideLabel = Component.translatable("signpalette.button.hide_panel");
        int hideTextY = hideRect.y() + (hideRect.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, hideLabel, hideRect.centerX(), hideTextY, 0xD9FFFFFF);
        if (hideHovered) {
            graphics.setTooltipForNextFrame(font, Component.translatable("signpalette.tooltip.hide_panel"), mouseX, mouseY);
        }
    }

    public record ActiveStyles(
            Integer rgbColor,
            boolean bold,
            boolean italic,
            boolean underlined,
            boolean strikethrough,
            boolean obfuscated
    ) {
        public boolean hasAny() {
            return rgbColor != null || bold || italic || underlined || strikethrough || obfuscated;
        }
    }

    /**
     * Evaluates the effective color and formatting state at {@code cursorPos} following Minecraft rules.
     */
    public static ActiveStyles computeActiveStylesAtCursor(String raw, int cursorPos) {
        if (raw == null || raw.isEmpty()) {
            return new ActiveStyles(null, false, false, false, false, false);
        }
        int limit = Math.max(0, Math.min(cursorPos, raw.length()));
        Integer color = null;
        boolean bold = false;
        boolean italic = false;
        boolean underlined = false;
        boolean strikethrough = false;
        boolean obfuscated = false;

        int i = 0;
        while (i < limit) {
            if (i + 8 <= limit && SignTextParser.isHexCodeAt(raw, i)) {
                color = Integer.parseInt(raw.substring(i + 2, i + 8), 16);
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 8;
            } else if (i + 2 <= limit && SignTextParser.isLegacyColorCodeAt(raw, i)) {
                color = SignTextParser.legacyColorRgb(raw.charAt(i + 1));
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 2;
            } else if (i + 2 <= limit && SignTextParser.isStyleCodeAt(raw, i)) {
                switch (Character.toLowerCase(raw.charAt(i + 1))) {
                    case 'l' -> bold = true;
                    case 'o' -> italic = true;
                    case 'n' -> underlined = true;
                    case 'm' -> strikethrough = true;
                    case 'k' -> obfuscated = true;
                    default -> {
                    }
                }
                i += 2;
            } else if (i + 2 <= limit && SignTextParser.isResetCodeAt(raw, i)) {
                color = null;
                bold = false;
                italic = false;
                underlined = false;
                strikethrough = false;
                obfuscated = false;
                i += 2;
            } else {
                i++;
            }
        }
        return new ActiveStyles(color, bold, italic, underlined, strikethrough, obfuscated);
    }
}
