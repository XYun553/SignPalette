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
 * Interactive horizontal rainbow Hue slider (0° -> 360°) backed by a persistent {@code 128×1}
 * linearly-filtered dynamic texture (uploaded once per client session).
 */
public final class HueSliderWidget {

    private static final float U_MIN = 0.5f / PaletteTextureMath.HUE_TEX_WIDTH;
    private static final float U_MAX = 1.0f - U_MIN;

    private float normalizedPos;
    private float emphasisAnim;
    private int cachedPureHueRgb = 0xFF0000;

    public void syncFromHue(float hueDegrees) {
        float h = ColorUtils.normalizeHue(hueDegrees);
        this.normalizedPos = h / 360.0f;
        this.cachedPureHueRgb = PaletteTextureMath.pureHueRgb(h);
    }

    /**
     * Updates the slider position from a clamped mouse X coordinate and returns the resulting hue in [0, 360).
     */
    public float updateFromMouse(PaletteLayout.Rect rect, double mouseX) {
        double span = Math.max(1.0, rect.width() - 1.0);
        this.normalizedPos = (float) ColorUtils.clamp((mouseX - rect.x()) / span, 0.0, 1.0);
        float h = ColorUtils.normalizeHue(this.normalizedPos * 360.0f);
        this.cachedPureHueRgb = PaletteTextureMath.pureHueRgb(h);
        return h;
    }

    public boolean hitTest(PaletteLayout.Rect rect, double mouseX, double mouseY) {
        if (rect.isEmpty()) {
            return false;
        }
        return mouseX >= rect.x() - 2 && mouseX <= rect.right() + 2
                && mouseY >= rect.y() - 2 && mouseY <= rect.bottom() + 2;
    }

    public void render(
            GuiGraphicsExtractor graphics,
            GlassRenderer glass,
            ColorWheelTextures textures,
            PaletteLayout.Rect rect,
            int mouseX,
            int mouseY,
            boolean dragging,
            float dtSeconds
    ) {
        if (rect.isEmpty()) {
            return;
        }
        boolean hovered = hitTest(rect, mouseX, mouseY);
        if (dragging) {
            graphics.requestCursor(CursorTypes.RESIZE_EW);
        } else if (hovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }

        float target = dragging ? 1.0f : (hovered ? 0.55f : 0.0f);
        emphasisAnim = GlassRenderer.approach(emphasisAnim, target, dtSeconds, 0.04f);

        int borderRadius = rect.height() >= 8 ? GlassRenderer.RADIUS_SWATCH : GlassRenderer.RADIUS_RECENT;
        PaletteTextureCache.DynamicHandle handle = textures.getHueTexture();
        if (handle != null) {
            glass.drawRoundedDynamicTexture(
                    graphics,
                    handle,
                    rect.x(),
                    rect.y(),
                    rect.width(),
                    rect.height(),
                    borderRadius,
                    U_MIN,
                    U_MAX,
                    0.5f,
                    0.5f
            );
        }

        int borderColor = ColorUtils.lerpArgb(0x2CFFFFFF, 0x66FFFFFF, emphasisAnim);
        glass.drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), borderRadius, borderColor);

        float cx = rect.x() + normalizedPos * Math.max(0, rect.width() - 1);
        glass.drawHueThumb(graphics, cx, rect.y(), rect.height(), cachedPureHueRgb, emphasisAnim);
    }
}
