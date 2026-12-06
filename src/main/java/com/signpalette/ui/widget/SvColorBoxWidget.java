package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.ColorWheelTextures;
import com.signpalette.ui.render.GlassRenderer;
import com.signpalette.ui.render.PaletteTextureCache;
import com.signpalette.ui.render.PaletteTextureMath;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Interactive 2D Saturation (X: 0 -> 1) / Value (Y: 1 -> 0) color selection box
 * backed by a persistent {@code 64×64} linearly-filtered dynamic texture.
 */
public final class SvColorBoxWidget {

    private static final float HALF_TEXEL = 0.5f / PaletteTextureMath.SV_TEX_SIZE;
    private static final float UV_MIN = HALF_TEXEL;
    private static final float UV_MAX = 1.0f - HALF_TEXEL;

    private float hoverAnim;

    /**
     * Extracts clamped {@code (saturation, value)} in {@code [0, 1]} from screen mouse coordinates.
     */
    public static float[] sampleFromMouse(PaletteLayout.Rect rect, double mouseX, double mouseY) {
        return new float[]{sampleSaturation(rect, mouseX), sampleValue(rect, mouseY)};
    }

    /**
     * Allocation-free saturation sample in {@code [0, 1]}.
     */
    public static float sampleSaturation(PaletteLayout.Rect rect, double mouseX) {
        double maxX = Math.max(1.0, rect.width() - 1.0);
        return (float) ColorUtils.clamp((mouseX - rect.x()) / maxX, 0.0, 1.0);
    }

    /**
     * Allocation-free value sample in {@code [0, 1]}.
     */
    public static float sampleValue(PaletteLayout.Rect rect, double mouseY) {
        double maxY = Math.max(1.0, rect.height() - 1.0);
        return (float) ColorUtils.clamp(1.0 - (mouseY - rect.y()) / maxY, 0.0, 1.0);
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

        PaletteTextureCache.DynamicHandle handle = textures.getSvTexture(hue);
        if (handle != null) {
            glass.drawRoundedDynamicTexture(
                    graphics,
                    handle,
                    rect.x(),
                    rect.y(),
                    rect.width(),
                    rect.height(),
                    GlassRenderer.RADIUS_SWATCH,
                    UV_MIN,
                    UV_MAX,
                    UV_MIN,
                    UV_MAX
            );
        }

        int borderColor = ColorUtils.lerpArgb(0x2EFFFFFF, 0x7AFFFFFF, hoverAnim);
        glass.drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), GlassRenderer.RADIUS_SWATCH, borderColor);

        float cx = rect.x() + ColorUtils.clamp(saturation, 0.0f, 1.0f) * Math.max(0, rect.width() - 1);
        float cy = rect.y() + (1.0f - ColorUtils.clamp(value, 0.0f, 1.0f)) * Math.max(0, rect.height() - 1);
        glass.drawPickerCursor(graphics, cx, cy, currentRgb);
    }
}
