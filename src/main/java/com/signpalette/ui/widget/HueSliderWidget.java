package com.signpalette.ui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import com.signpalette.ui.render.ColorWheelTextures;
import com.signpalette.ui.render.GlassRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * Interactive horizontal rainbow Hue slider (0° -> 360°) with smooth capsule thumb feedback.
 */
public final class HueSliderWidget {

    private float normalizedPos;
    private float emphasisAnim;

    public void syncFromHue(float hueDegrees) {
        this.normalizedPos = ColorUtils.normalizeHue(hueDegrees) / 360.0f;
    }

    /**
     * Updates the slider position from a clamped mouse X coordinate and returns the resulting hue in [0, 360).
     */
    public float updateFromMouse(PaletteLayout.Rect rect, double mouseX) {
        double span = Math.max(1.0, rect.width() - 1.0);
        this.normalizedPos = (float) ColorUtils.clamp((mouseX - rect.x()) / span, 0.0, 1.0);
        return ColorUtils.normalizeHue(this.normalizedPos * 360.0f);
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

        ColorWheelTextures.TextureHandle handle = textures.getHueTexture(
                rect.width(),
                rect.height(),
                glass.getPixelScale()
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

        int borderRadius = Math.max(1, Math.min(GlassRenderer.RADIUS_SWATCH, rect.height() / 2));
        int borderColor = ColorUtils.lerpArgb(0x2CFFFFFF, 0x66FFFFFF, emphasisAnim);
        glass.drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), borderRadius, borderColor);

        float cx = rect.x() + normalizedPos * Math.max(0, rect.width() - 1);
        int pureHueRgb = ColorUtils.hsvToRgb(normalizedPos * 360.0f, 1.0f, 1.0f);
        glass.drawHueThumb(graphics, cx, rect.y(), rect.height(), pureHueRgb, emphasisAnim);
    }
}
