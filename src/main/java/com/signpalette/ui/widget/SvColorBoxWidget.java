package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.ColorWheelTextures;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * Interactive 2D Saturation (X: 0 -> 1) / Value (Y: 1 -> 0) color selection box.
 */
public final class SvColorBoxWidget {

    private float hoverAnim;

    /**
     * Extracts clamped {@code (saturation, value)} in {@code [0, 1]} from screen mouse coordinates.
     */
    public static float[] sampleFromMouse(PaletteLayout.Rect rect, double mouseX, double mouseY) {
        double maxX = Math.max(1.0, rect.width() - 1.0);
        double maxY = Math.max(1.0, rect.height() - 1.0);
        float s = (float) ColorUtils.clamp((mouseX - rect.x()) / maxX, 0.0, 1.0);
        float v = (float) ColorUtils.clamp(1.0 - (mouseY - rect.y()) / maxY, 0.0, 1.0);
        return new float[]{s, v};
    }

    public void render(
            GuiGraphicsExtractor graphics,
            GlassRenderer glass,
            ColorWheelTextures textures,
            PaletteLayout.Rect rect,
            float hue,
            float saturation,
            float value,
            int currentRgb,
            int mouseX,
            int mouseY,
            boolean dragging,
            float dtSeconds
    ) {
        if (rect.isEmpty()) {
            return;
        }
        boolean hovered = rect.contains(mouseX, mouseY);
        if (hovered || dragging) {
            graphics.requestCursor(CursorTypes.CROSSHAIR);
        }

        float target = dragging ? 1.0f : (hovered ? 0.65f : 0.0f);
        hoverAnim = GlassRenderer.approach(hoverAnim, target, dtSeconds, 0.042f);

        ColorWheelTextures.TextureHandle handle = textures.getSvTexture(
                rect.width(),
                rect.height(),
                glass.getPixelScale(),
                hue
        );
        if (handle != null) {
            graphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    handle.id(),
                    rect.x(),
                    rect.y(),
                    0.0f,
                    0.0f,
                    rect.width(),
                    rect.height(),
                    handle.texWidth(),
                    handle.texHeight(),
                    handle.texWidth(),
                    handle.texHeight(),
                    0xFFFFFFFF
            );
        }

        int borderColor = ColorUtils.lerpArgb(0x2EFFFFFF, 0x7AFFFFFF, hoverAnim);
        glass.drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), GlassRenderer.RADIUS_SWATCH, borderColor);

        float cx = rect.x() + ColorUtils.clamp(saturation, 0.0f, 1.0f) * Math.max(0, rect.width() - 1);
        float cy = rect.y() + (1.0f - ColorUtils.clamp(value, 0.0f, 1.0f)) * Math.max(0, rect.height() - 1);
        glass.drawPickerCursor(graphics, cx, cy, currentRgb);
    }
}
