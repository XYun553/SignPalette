package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.ColorWheelTextures;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * Compact gradient endpoint selector (起始色 / ⇄ / 终点色), active-slot caption,
 * and cached HiDPI horizontal linear gradient preview bar.
 */
public final class GradientControlsWidget {

    private float startHover;
    private float startPress;
    private float endHover;
    private float endPress;
    private float swapHover;
    private float swapPress;
    private float barHover;

    private boolean startPressed;
    private boolean endPressed;
    private boolean swapPressed;

    public boolean mouseClicked(
            PaletteLayout layout,
            double mouseX,
            double mouseY,
            Runnable onSelectStart,
            Runnable onSelectEnd,
            Runnable onSwap
    ) {
        if (layout.gradStartSlot().contains(mouseX, mouseY)) {
            startPressed = true;
            onSelectStart.run();
            return true;
        }
        if (layout.gradEndSlot().contains(mouseX, mouseY)) {
            endPressed = true;
            onSelectEnd.run();
            return true;
        }
        if (layout.gradSwapButton().contains(mouseX, mouseY)) {
            swapPressed = true;
            onSwap.run();
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        startPressed = false;
        endPressed = false;
        swapPressed = false;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            ColorWheelTextures textures,
            PaletteLayout layout,
            int startRgb,
            int endRgb,
            boolean editingStart,
            boolean uppercaseHex,
            int mouseX,
            int mouseY,
            float dtSeconds
    ) {
        PaletteLayout.Rect startRect = layout.gradStartSlot();
        PaletteLayout.Rect swapRect = layout.gradSwapButton();
        PaletteLayout.Rect endRect = layout.gradEndSlot();
        PaletteLayout.Rect barRect = layout.gradPreviewBar();

        boolean startHovered = startRect.contains(mouseX, mouseY);
        boolean swapHovered = swapRect.contains(mouseX, mouseY);
        boolean endHovered = endRect.contains(mouseX, mouseY);
        boolean barHovered = barRect.contains(mouseX, mouseY);

        if (startHovered || swapHovered || endHovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }

        startHover = GlassRenderer.approach(startHover, startHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        startPress = GlassRenderer.approach(startPress, startPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);
        endHover = GlassRenderer.approach(endHover, endHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        endPress = GlassRenderer.approach(endPress, endPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);
        swapHover = GlassRenderer.approach(swapHover, swapHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);
        swapPress = GlassRenderer.approach(swapPress, swapPressed ? 1.0f : 0.0f, dtSeconds, 0.03f);
        barHover = GlassRenderer.approach(barHover, barHovered ? 1.0f : 0.0f, dtSeconds, 0.042f);

        renderSlot(
                graphics, font, glass, startRect, startRgb, editingStart,
                startHover, startPress, Component.translatable("signpalette.gradient.start")
        );
        renderSlot(
                graphics, font, glass, endRect, endRgb, !editingStart,
                endHover, endPress, Component.translatable("signpalette.gradient.end")
        );

        // Swap button "⇄"
        glass.drawGlassButton(graphics, swapRect, GlassRenderer.RADIUS_CONTROL, swapHover, swapPress, false, true, true, 0.0f);
        int swapTextY = swapRect.y() + (swapRect.height() - font.lineHeight) / 2 + 1;
        graphics.centeredText(
                font,
                Component.translatable("signpalette.button.swap_gradient"),
                swapRect.centerX(),
                swapTextY,
                swapHovered ? 0xF5FFFFFF : 0xCCFFFFFF
        );

        // Subtle "正在编辑：起始色 / 终点色" caption when vertical space permits
        int hintY = layout.gradEditingLabelY();
        if (hintY >= 0) {
            int activeRgb = editingStart ? startRgb : endRgb;
            Component caption = Component.translatable(
                    editingStart ? "signpalette.gradient.editing_start" : "signpalette.gradient.editing_end"
            );
            int capW = font.width(caption);
            int dotSize = 4;
            int totalW = dotSize + 3 + capW;
            int startX = barRect.centerX() - totalW / 2;
            glass.drawRoundedFill(graphics, startX, hintY + 2, dotSize, dotSize, 2, ColorUtils.withAlpha(activeRgb, 0xFF));
            glass.drawRoundedBorder(graphics, startX, hintY + 2, dotSize, dotSize, 2, 0x66FFFFFF);
            graphics.text(font, caption, startX + dotSize + 3, hintY, 0xA8FFFFFF, false);
        }

        // Cached horizontal linear gradient preview bar (zero per-frame GPU uploads)
        if (!barRect.isEmpty()) {
            ColorWheelTextures.TextureHandle handle = textures.getGradientTexture(
                    barRect.width(),
                    barRect.height(),
                    glass.getPixelScale(),
                    startRgb,
                    endRgb
            );
            if (handle != null) {
                graphics.blit(
                        RenderPipelines.GUI_TEXTURED,
                        handle.id(),
                        barRect.x(),
                        barRect.y(),
                        0.0f,
                        0.0f,
                        barRect.width(),
                        barRect.height(),
                        handle.texWidth(),
                        handle.texHeight(),
                        handle.texWidth(),
                        handle.texHeight(),
                        0xFFFFFFFF
                );
            }
            int barRadius = Math.max(1, Math.min(GlassRenderer.RADIUS_SWATCH, barRect.height() / 2));
            int borderCol = ColorUtils.lerpArgb(0x36FFFFFF, 0x7AFFFFFF, barHover);
            glass.drawRoundedBorder(graphics, barRect.x(), barRect.y(), barRect.width(), barRect.height(), barRadius, borderCol);
        }

        // Tooltips
        String startCode = "&#" + ColorUtils.rgbToHex(startRgb, uppercaseHex);
        String endCode = "&#" + ColorUtils.rgbToHex(endRgb, uppercaseHex);
        if (startHovered) {
            Component styled = Component.literal(startCode).withStyle(Style.EMPTY.withColor(PresetColorGrid.readableTooltipRgb(startRgb)));
            graphics.setTooltipForNextFrame(
                    font,
                    Component.translatable(
                            editingStart ? "signpalette.tooltip.gradient_start_active" : "signpalette.tooltip.gradient_start",
                            styled
                    ),
                    mouseX,
                    mouseY
            );
        } else if (endHovered) {
            Component styled = Component.literal(endCode).withStyle(Style.EMPTY.withColor(PresetColorGrid.readableTooltipRgb(endRgb)));
            graphics.setTooltipForNextFrame(
                    font,
                    Component.translatable(
                            !editingStart ? "signpalette.tooltip.gradient_end_active" : "signpalette.tooltip.gradient_end",
                            styled
                    ),
                    mouseX,
                    mouseY
            );
        } else if (swapHovered) {
            graphics.setTooltipForNextFrame(font, Component.translatable("signpalette.tooltip.swap_gradient"), mouseX, mouseY);
        } else if (barHovered) {
            Component cStart = Component.literal(startCode).withStyle(Style.EMPTY.withColor(PresetColorGrid.readableTooltipRgb(startRgb)));
            Component cEnd = Component.literal(endCode).withStyle(Style.EMPTY.withColor(PresetColorGrid.readableTooltipRgb(endRgb)));
            graphics.setTooltipForNextFrame(
                    font,
                    Component.translatable("signpalette.tooltip.gradient_preview", cStart, cEnd),
                    mouseX,
                    mouseY
            );
        }
    }

    private static void renderSlot(
            GuiGraphicsExtractor graphics,
            Font font,
            GlassRenderer glass,
            PaletteLayout.Rect rect,
            int rgb,
            boolean active,
            float hoverAnim,
            float pressAnim,
            Component label
    ) {
        if (rect.isEmpty()) {
            return;
        }
        glass.drawGlassButton(graphics, rect, GlassRenderer.RADIUS_CONTROL, hoverAnim, pressAnim, active, false, true, 0.0f);

        boolean ultraNarrow = rect.width() < 40;
        int dotSize = ultraNarrow ? 5 : Math.max(7, Math.min(9, rect.height() - 6));
        int labelW = font.width(label);
        int gap = ultraNarrow ? 1 : (rect.width() < 50 ? 2 : 3);
        int marginX = ultraNarrow ? 2 : 3;
        int contentW = dotSize + gap + labelW;
        int contentX = Math.max(rect.x() + marginX, rect.centerX() - contentW / 2);
        int dotY = rect.y() + (rect.height() - dotSize) / 2;

        graphics.enableScissor(
                rect.x() + 1,
                rect.y() + 1,
                Math.max(rect.x() + 1, rect.right() - 1),
                Math.max(rect.y() + 1, rect.bottom() - 1)
        );
        glass.drawRoundedFill(graphics, contentX, dotY, dotSize, dotSize, 2, ColorUtils.withAlpha(rgb, 0xFF));
        int dotBorder = ColorUtils.relativeLuminance(rgb) > 0.78 ? 0x48000000 : (active ? 0xCCFFFFFF : 0x55FFFFFF);
        glass.drawRoundedBorder(graphics, contentX, dotY, dotSize, dotSize, 2, dotBorder);

        int textY = rect.y() + (rect.height() - font.lineHeight) / 2 + 1;
        graphics.text(font, label, contentX + dotSize + gap, textY, active ? 0xF7FFFFFF : 0xC8FFFFFF, true);
        graphics.disableScissor();
    }
}
