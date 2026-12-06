package com.signpalette.ui.render;

import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/**
 * Backend-agnostic (OpenGL &amp; Vulkan safe) liquid-frosted-glass 2D renderer built strictly on
 * Minecraft 26.3's {@link GuiGraphicsExtractor} and tiny persistent pure-white 9-slice masks
 * from {@link PaletteTextureCache} tinted directly on the GPU.
 * <p>
 * Eliminates all per-panel full-size {@code DynamicTexture} baking, all per-frame CPU pixel loops,
 * and all 1px-strip {@code fill()} divider spam. Hover/press transitions modulate ARGB tint only
 * (zero texture allocations, zero uploads).
 */
public final class GlassRenderer {

    public static final int RADIUS_RECENT = 2;
    public static final int RADIUS_SWATCH = 4;
    public static final int RADIUS_CONTROL = 6;
    public static final int RADIUS_SEGMENT = 6;
    public static final int RADIUS_PILL = 10;
    public static final int RADIUS_PANEL = 10;

    public enum PanelSlot {
        LEFT_PANEL,
        RIGHT_PANEL,
        PREVIEW_BAR
    }

    private final PaletteTextureCache cache;
    private final TextureManager textureManager;

    public GlassRenderer(TextureManager textureManager) {
        this.textureManager = textureManager;
        this.cache = PaletteTextureCache.getInstance();
        this.cache.ensureStaticInitialized(textureManager);
    }

    /**
     * Ensures the global persistent texture cache is active (O(1) no-op after first initialization).
     */
    public void ensureReady() {
        cache.ensureStaticInitialized(textureManager);
    }

    /**
     * Framerate-independent exponential damping helper.
     * With {@code timeConstant = 0.042f}, transitions settle (~95%) in roughly 125ms.
     */
    public static float approach(float current, float target, float dtSeconds, float timeConstant) {
        if (Math.abs(target - current) < 0.001f) {
            return target;
        }
        float clampedDt = ColorUtils.clamp(dtSeconds, 0.0f, 0.1f);
        float factor = 1.0f - (float) Math.exp(-clampedDt / Math.max(0.001f, timeConstant));
        return current + (target - current) * factor;
    }

    /**
     * Draws a translucent liquid-frosted-glass panel using only tiny pre-baked 9-slice masks + GPU tint:
     * soft ambient Gaussian drop shadow, neutral smoked-glass rounded fill, gentle overhead vertical sheen,
     * subtle top specular catchlight, and crisp hairline rim. Zero full-size textures, zero uploads.
     */
    public void drawGlassPanel(GuiGraphicsExtractor graphics, PanelSlot slot, PaletteLayout.Rect rect, int radius) {
        if (rect.isEmpty()) {
            return;
        }
        drawGlassPanel(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius);
    }

    /**
     * Primitive-coordinate overload of {@link #drawGlassPanel(GuiGraphicsExtractor, PanelSlot, PaletteLayout.Rect, int)}.
     */
    public void drawGlassPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int effectiveRadius = clampLogicalRadius(radius, width, height);
        PaletteTextureCache.NineSliceMask shadow = cache.getShadowMask();
        if (shadow != null) {
            int pad = PaletteTextureMath.SHADOW_PAD;
            // +1px downward offset for gentle floating ambient drop shadow (center slice skipped)
            drawNineSlice(graphics, shadow, x - pad, y - pad + 1, width + pad * 2, height + pad * 2, 0x45000000, false, false);
        }

        // Neutral smoked-glass translucent body (zero neon / blue-purple cast)
        PaletteTextureCache.NineSliceMask fill = cache.getFillMask(effectiveRadius);
        drawNineSlice(graphics, fill, x, y, width, height, 0xB216191F, true, false);

        // Soft upper liquid-glass reflection (top corner band matches fillGradient start alpha for seamless fade)
        int c = Math.min(fill.corner(), Math.min(width / 2, height / 2));
        if (height >= 16 && c > 0) {
            drawNineSliceTopBand(graphics, fill, x, y, width, c, 0x11FFFFFF);
            int gradTop = y + c;
            int sheenBottom = Math.min(y + height - c, y + Math.max(c + 4, (int) (height * 0.40f)));
            if (sheenBottom > gradTop && width > 4) {
                graphics.fillGradient(x, gradTop, x + width, sheenBottom, 0x11FFFFFF, 0x00FFFFFF);
            }
            int lowerTop = Math.max(gradTop, y + (int) (height * 0.55f));
            int lowerBottom = y + height - c;
            if (lowerBottom > lowerTop && width > 4) {
                graphics.fillGradient(x, lowerTop, x + width, lowerBottom, 0x0006080C, 0x0E06080C);
                drawNineSliceBottomBand(graphics, fill, x, lowerBottom, width, c, 0x0E06080C);
            }
        }

        // Crisp top-lit outer specular rim (base border + shoulder highlight + overhead tapered catchlight)
        PaletteTextureCache.NineSliceMask border = cache.getBorderMask(effectiveRadius);
        drawNineSlice(graphics, border, x, y, width, height, 0x20FFFFFF, false, true);
        if (c > 0) {
            drawNineSliceTopStrip(graphics, border, x, y, width, Math.min(c, 3), 0x28FFFFFF);
        }

        int specInset = Math.min(Math.max(2, fill.radius()), width / 2);
        int specW = width - specInset * 2;
        if (specW > 6) {
            Identifier hairline = cache.getHairlineId();
            blitFullTinted(graphics, hairline, x + specInset, y, specW, 1,
                    PaletteTextureMath.HAIRLINE_TEX_WIDTH, PaletteTextureMath.HAIRLINE_TEX_HEIGHT, 0x3CFFFFFF);
            if (height >= 18) {
                blitFullTinted(graphics, hairline, x + specInset, y + 1, specW, 1,
                        PaletteTextureMath.HAIRLINE_TEX_WIDTH, PaletteTextureMath.HAIRLINE_TEX_HEIGHT, 0x14FFFFFF);
            }
        }
    }

    /**
     * Draws a smooth anti-aliased rounded filled rectangle using a pre-baked tintable 9-slice mask.
     */
    public void drawRoundedFill(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        int effective = clampLogicalRadius(radius, width, height);
        PaletteTextureCache.NineSliceMask mask = cache.getFillMask(effective);
        drawNineSlice(graphics, mask, x, y, width, height, argb, true, false);
    }

    /**
     * Draws a crisp anti-aliased 1px inner rounded border using a pre-baked tintable 9-slice mask.
     */
    public void drawRoundedBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        int effective = clampLogicalRadius(radius, width, height);
        PaletteTextureCache.NineSliceMask mask = cache.getBorderMask(effective);
        drawNineSlice(graphics, mask, x, y, width, height, argb, false, true);
    }

    /**
     * Draws a delicate top-lit specular glass border reusing the single pure-white {@code BORDER} 9-slice mask.
     */
    public void drawTopLitBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        int alpha = (argb >>> 24) & 0xFF;
        if (width <= 0 || height <= 0 || alpha == 0) {
            return;
        }
        int rgb = argb & 0x00FFFFFF;
        int effective = clampLogicalRadius(radius, width, height);
        PaletteTextureCache.NineSliceMask mask = cache.getBorderMask(effective);

        int baseAlpha = Math.max(1, Math.round(alpha * 0.56f));
        drawNineSlice(graphics, mask, x, y, width, height, (baseAlpha << 24) | rgb, false, true);

        int topExtraAlpha = Math.round(alpha * 0.44f);
        if (topExtraAlpha > 0) {
            int stripH = Math.min(mask.corner(), Math.min(2, height / 2));
            if (stripH > 0) {
                drawNineSliceTopStrip(graphics, mask, x, y, width, stripH, (topExtraAlpha << 24) | rgb);
            }
        }
    }

    /**
     * Draws a rounded glass card with both fill and crisp inner border.
     */
    public void drawRoundedCard(
            GuiGraphicsExtractor graphics,
            PaletteLayout.Rect rect,
            int radius,
            int fillArgb,
            int borderArgb
    ) {
        drawRoundedCard(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, fillArgb, borderArgb);
    }

    /**
     * Primitive-coordinate overload of {@link #drawRoundedCard(GuiGraphicsExtractor, PaletteLayout.Rect, int, int, int)}.
     */
    public void drawRoundedCard(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int width,
            int height,
            int radius,
            int fillArgb,
            int borderArgb
    ) {
        drawRoundedFill(graphics, x, y, width, height, radius, fillArgb);
        drawRoundedBorder(graphics, x, y, width, height, radius, borderArgb);
    }

    /**
     * Draws a refined, translucent liquid-glass button with subtle top highlight reflection,
     * smooth hover/press interpolation, and optional active or confirmed glow state (tint-only, zero uploads).
     */
    public void drawGlassButton(
            GuiGraphicsExtractor graphics,
            PaletteLayout.Rect rect,
            int radius,
            float hoverAnim,
            float pressAnim,
            boolean active,
            boolean subtle,
            boolean enabled,
            float confirmedGlow
    ) {
        if (rect.isEmpty()) {
            return;
        }
        int x = rect.x();
        int y = rect.y();
        int w = rect.width();
        int h = rect.height();

        float hv = enabled ? ColorUtils.clamp(hoverAnim, 0.0f, 1.0f) : 0.0f;
        float p = enabled ? ColorUtils.clamp(pressAnim, 0.0f, 1.0f) : 0.0f;
        float c = ColorUtils.clamp(confirmedGlow, 0.0f, 1.0f);

        if (active || c > 0.02f) {
            int haloAlpha = Math.max(active ? 0x26 : 0, Math.round(c * 0x42));
            drawRoundedBorder(graphics, x - 1, y - 1, w + 2, h + 2, radius, (haloAlpha << 24) | 0xFFFFFF);
        }

        int idleFill;
        int hoverFill;
        if (!enabled) {
            idleFill = 0x0AFFFFFF;
            hoverFill = 0x0AFFFFFF;
        } else if (active) {
            idleFill = 0x2FFFFFFF;
            hoverFill = 0x40FFFFFF;
        } else if (subtle) {
            idleFill = 0x0EFFFFFF;
            hoverFill = 0x22FFFFFF;
        } else {
            idleFill = 0x16FFFFFF;
            hoverFill = 0x2BFFFFFF;
        }

        int fill = ColorUtils.lerpArgb(idleFill, hoverFill, hv);
        if (c > 0.01f) {
            fill = ColorUtils.lerpArgb(fill, 0x34FFFFFF, c);
        }
        if (p > 0.01f) {
            fill = ColorUtils.lerpArgb(fill, 0x10080A0E, p * 0.65f);
        }
        drawRoundedFill(graphics, x, y, w, h, radius, fill);

        if (enabled && h >= 10) {
            int sheenH = Math.max(4, h / 2);
            int sheenAlpha = active ? 0x14 : Math.round((subtle ? 0x07 : 0x0B) + hv * 0x0A + c * 0x0C);
            PaletteTextureCache.NineSliceMask fillMask = cache.getFillMask(clampLogicalRadius(radius, w, h));
            int topH = Math.min(fillMask.corner(), sheenH);
            drawNineSliceTopBand(graphics, fillMask, x, y, w, topH, (sheenAlpha << 24) | 0xFFFFFF);
            if (sheenH > topH) {
                graphics.fillGradient(x, y + topH, x + w, y + sheenH, (sheenAlpha << 24) | 0xFFFFFF, 0x00FFFFFF);
            }
        }

        int idleBorder = !enabled ? 0x14FFFFFF : (active ? 0xD9FFFFFF : (subtle ? 0x1BFFFFFF : 0x24FFFFFF));
        int hoverBorder = !enabled ? 0x14FFFFFF : (active ? 0xF2FFFFFF : (subtle ? 0x4EFFFFFF : 0x6AFFFFFF));
        int border = ColorUtils.lerpArgb(idleBorder, hoverBorder, hv);
        if (c > 0.01f) {
            border = ColorUtils.lerpArgb(border, 0xE6FFFFFF, c);
        }
        if (active || c > 0.25f) {
            drawRoundedBorder(graphics, x, y, w, h, radius, border);
        } else {
            drawTopLitBorder(graphics, x, y, w, h, radius, border);
        }
    }

    /**
     * Draws a color swatch with smooth anti-aliased rounded corners and optional hover/selected ring.
     */
    public void drawSwatch(
            GuiGraphicsExtractor graphics,
            PaletteLayout.Rect rect,
            int radius,
            int rgb,
            float hoverAnim,
            float pressAnim,
            boolean selected
    ) {
        if (rect.isEmpty()) {
            return;
        }
        drawSwatch(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, rgb, hoverAnim, pressAnim, selected);
    }

    /**
     * Zero-allocation primitive-coordinate overload of {@link #drawSwatch}.
     */
    public void drawSwatch(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int width,
            int height,
            int radius,
            int rgb,
            float hoverAnim,
            float pressAnim,
            boolean selected
    ) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int displayRgb = rgb & 0x00FFFFFF;
        if (pressAnim > 0.01f) {
            displayRgb = ColorUtils.lerpArgb(0xFF000000 | displayRgb, 0xFF000000, pressAnim * 0.16f) & 0x00FFFFFF;
        }

        if (selected || hoverAnim > 0.02f) {
            int haloAlpha = selected ? 0x54 : Math.round(hoverAnim * 0x3E);
            drawRoundedBorder(graphics, x - 1, y - 1, width + 2, height + 2, radius, (haloAlpha << 24) | 0xFFFFFF);
        }

        drawRoundedFill(graphics, x, y, width, height, radius, ColorUtils.withAlpha(displayRgb, 0xFF));

        int baseBorder = ColorUtils.relativeLuminance(displayRgb) > 0.78 ? 0x3E000000 : 0x26FFFFFF;
        int borderColor = selected
                ? 0xEBFFFFFF
                : ColorUtils.lerpArgb(baseBorder, 0xBAFFFFFF, hoverAnim);
        drawRoundedBorder(graphics, x, y, width, height, radius, borderColor);
    }

    /**
     * Draws a delicate tapered horizontal hairline divider in a <strong>single</strong> {@code blit} call
     * (replaces the old 13-call per-segment {@code fill()} loop).
     */
    public void drawHairlineDivider(GuiGraphicsExtractor graphics, int x, int y, int width, int centerAlpha) {
        if (width <= 4 || centerAlpha <= 0) {
            return;
        }
        int col = (Math.min(255, centerAlpha) << 24) | 0xFFFFFF;
        blitFullTinted(
                graphics,
                cache.getHairlineId(),
                x,
                y,
                width,
                1,
                PaletteTextureMath.HAIRLINE_TEX_WIDTH,
                PaletteTextureMath.HAIRLINE_TEX_HEIGHT,
                col
        );
    }

    /**
     * Draws a rectangular dynamic texture (such as the {@code 64×64} SV box, {@code 128×1} Hue strip,
     * or {@code 64×1} gradient strip) cleanly inset at its top/bottom 1–2 rows so opaque corners never
     * poke outside the anti-aliased rounded border overlaid on top.
     */
    public void drawRoundedDynamicTexture(
            GuiGraphicsExtractor graphics,
            PaletteTextureCache.DynamicHandle handle,
            int x,
            int y,
            int width,
            int height,
            int radius,
            float u0,
            float u1,
            float v0,
            float v1
    ) {
        if (handle == null || width <= 0 || height <= 0) {
            return;
        }
        float uSpan = u1 - u0;
        float vSpan = v1 - v0;
        float invW = 1.0f / width;
        float invH = 1.0f / height;

        if (radius >= 4 && width > 6 && height > 6) {
            // 5 bands matching circle r = 4 (row 0 inset 2px, row 1 inset 1px, middle full width)
            blitDynamicBand(graphics, handle, x + 2, y, x + width - 2, y + 1,
                    u0 + uSpan * (2 * invW), u1 - uSpan * (2 * invW), v0, v0 + vSpan * invH);
            blitDynamicBand(graphics, handle, x + 1, y + 1, x + width - 1, y + 2,
                    u0 + uSpan * invW, u1 - uSpan * invW, v0 + vSpan * invH, v0 + vSpan * (2 * invH));
            blitDynamicBand(graphics, handle, x, y + 2, x + width, y + height - 2,
                    u0, u1, v0 + vSpan * (2 * invH), v1 - vSpan * (2 * invH));
            blitDynamicBand(graphics, handle, x + 1, y + height - 2, x + width - 1, y + height - 1,
                    u0 + uSpan * invW, u1 - uSpan * invW, v1 - vSpan * (2 * invH), v1 - vSpan * invH);
            blitDynamicBand(graphics, handle, x + 2, y + height - 1, x + width - 2, y + height,
                    u0 + uSpan * (2 * invW), u1 - uSpan * (2 * invW), v1 - vSpan * invH, v1);
        } else if (radius >= 2 && width > 4 && height > 3) {
            // 3 bands matching circle r = 2 (top & bottom 1px inset by 1px)
            blitDynamicBand(graphics, handle, x + 1, y, x + width - 1, y + 1,
                    u0 + uSpan * invW, u1 - uSpan * invW, v0, v0 + vSpan * invH);
            blitDynamicBand(graphics, handle, x, y + 1, x + width, y + height - 1,
                    u0, u1, v0 + vSpan * invH, v1 - vSpan * invH);
            blitDynamicBand(graphics, handle, x + 1, y + height - 1, x + width - 1, y + height,
                    u0 + uSpan * invW, u1 - uSpan * invW, v1 - vSpan * invH, v1);
        } else {
            blitDynamicBand(graphics, handle, x, y, x + width, y + height, u0, u1, v0, v1);
        }
    }

    /**
     * Draws the 2x-supersampled linearly-filtered double-ring SV color picker cursor centered at {@code (cx, cy)}.
     */
    public void drawPickerCursor(GuiGraphicsExtractor graphics, float cx, float cy, int pickedRgb) {
        int size = PaletteTextureMath.CURSOR_LOGICAL_SIZE;
        int tex = size * PaletteTextureMath.CURSOR_SUPERSAMPLE;
        int drawX = Math.round(cx - size * 0.5f);
        int drawY = Math.round(cy - size * 0.5f);
        blitFullTinted(graphics, cache.getPickerDotId(), drawX, drawY, size, size, tex, tex, ColorUtils.withAlpha(pickedRgb, 0xFF));
        blitFullTinted(graphics, cache.getPickerRingId(), drawX, drawY, size, size, tex, tex, 0xFFFFFFFF);
    }

    /**
     * Draws the 2x-supersampled linearly-filtered rounded capsule thumb for the horizontal hue slider.
     */
    public void drawHueThumb(GuiGraphicsExtractor graphics, float cx, int barY, int barH, int pureHueRgb, float emphasis) {
        int extraH = Math.round(emphasis * 2.0f);
        int drawW = PaletteTextureMath.THUMB_LOGICAL_W;
        int drawH = Math.max(barH + 2, PaletteTextureMath.THUMB_LOGICAL_H) + extraH;
        int drawX = Math.round(cx - drawW * 0.5f);
        int drawY = barY + (barH - drawH) / 2;
        int texW = PaletteTextureMath.THUMB_LOGICAL_W * PaletteTextureMath.THUMB_SUPERSAMPLE;
        int texH = PaletteTextureMath.THUMB_LOGICAL_H * PaletteTextureMath.THUMB_SUPERSAMPLE;

        blitFullTinted(graphics, cache.getHueThumbFillId(), drawX, drawY, drawW, drawH, texW, texH, ColorUtils.withAlpha(pureHueRgb, 0xFF));
        blitFullTinted(graphics, cache.getHueThumbFrameId(), drawX, drawY, drawW, drawH, texW, texH, 0xFFFFFFFF);
    }

    private static int clampLogicalRadius(int radius, int width, int height) {
        int maxAllowed = Math.max(1, Math.min(width, height) / 2);
        return Math.min(radius, maxAllowed);
    }

    private static void drawNineSlice(
            GuiGraphicsExtractor graphics,
            PaletteTextureCache.NineSliceMask mask,
            int x,
            int y,
            int width,
            int height,
            int argb,
            boolean drawCenter,
            boolean thinEdges
    ) {
        int c = mask.corner();
        int ts = mask.texSize();
        int cw = Math.min(c, width / 2);
        int ch = Math.min(c, height / 2);
        int midW = width - cw * 2;
        int midH = height - ch * 2;
        Identifier id = mask.id();

        if (cw > 0 && ch > 0) {
            blitRegion(graphics, id, x, y, 0, 0, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, id, x + width - cw, y, ts - cw, 0, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, id, x, y + height - ch, 0, ts - ch, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, id, x + width - cw, y + height - ch, ts - cw, ts - ch, cw, ch, cw, ch, ts, argb);
        }
        if (midW > 0 && ch > 0) {
            int eh = thinEdges ? Math.min(ch, 2) : ch;
            blitRegion(graphics, id, x + cw, y, c, 0, midW, eh, PaletteTextureMath.SLICE_CENTER_TEXELS, eh, ts, argb);
            blitRegion(graphics, id, x + cw, y + height - eh, c, ts - eh, midW, eh, PaletteTextureMath.SLICE_CENTER_TEXELS, eh, ts, argb);
        }
        if (cw > 0 && midH > 0) {
            int ew = thinEdges ? Math.min(cw, 2) : cw;
            blitRegion(graphics, id, x, y + ch, 0, c, ew, midH, ew, PaletteTextureMath.SLICE_CENTER_TEXELS, ts, argb);
            blitRegion(graphics, id, x + width - ew, y + ch, ts - ew, c, ew, midH, ew, PaletteTextureMath.SLICE_CENTER_TEXELS, ts, argb);
        }
        if (drawCenter && midW > 0 && midH > 0) {
            blitRegion(graphics, id, x + cw, y + ch, c, c, midW, midH,
                    PaletteTextureMath.SLICE_CENTER_TEXELS, PaletteTextureMath.SLICE_CENTER_TEXELS, ts, argb);
        }
    }

    private static void drawNineSliceTopBand(
            GuiGraphicsExtractor graphics,
            PaletteTextureCache.NineSliceMask mask,
            int x,
            int y,
            int width,
            int bandH,
            int argb
    ) {
        int c = mask.corner();
        int ts = mask.texSize();
        int cw = Math.min(c, width / 2);
        int ch = Math.min(c, bandH);
        int midW = width - cw * 2;
        Identifier id = mask.id();
        if (ch <= 0) {
            return;
        }
        if (cw > 0) {
            blitRegion(graphics, id, x, y, 0, 0, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, id, x + width - cw, y, ts - cw, 0, cw, ch, cw, ch, ts, argb);
        }
        if (midW > 0) {
            blitRegion(graphics, id, x + cw, y, c, 0, midW, ch, PaletteTextureMath.SLICE_CENTER_TEXELS, ch, ts, argb);
        }
    }

    private static void drawNineSliceBottomBand(
            GuiGraphicsExtractor graphics,
            PaletteTextureCache.NineSliceMask mask,
            int x,
            int y,
            int width,
            int bandH,
            int argb
    ) {
        int c = mask.corner();
        int ts = mask.texSize();
        int cw = Math.min(c, width / 2);
        int ch = Math.min(c, bandH);
        int midW = width - cw * 2;
        Identifier id = mask.id();
        if (ch <= 0) {
            return;
        }
        if (cw > 0) {
            blitRegion(graphics, id, x, y, 0, ts - ch, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, id, x + width - cw, y, ts - cw, ts - ch, cw, ch, cw, ch, ts, argb);
        }
        if (midW > 0) {
            blitRegion(graphics, id, x + cw, y, c, ts - ch, midW, ch, PaletteTextureMath.SLICE_CENTER_TEXELS, ch, ts, argb);
        }
    }

    private static void drawNineSliceTopStrip(
            GuiGraphicsExtractor graphics,
            PaletteTextureCache.NineSliceMask borderMask,
            int x,
            int y,
            int width,
            int stripH,
            int argb
    ) {
        drawNineSliceTopBand(graphics, borderMask, x, y, width, stripH, argb);
    }

    private static void blitDynamicBand(
            GuiGraphicsExtractor graphics,
            PaletteTextureCache.DynamicHandle handle,
            int x0,
            int y0,
            int x1,
            int y1,
            float u0,
            float u1,
            float v0,
            float v1
    ) {
        if (x1 > x0 && y1 > y0) {
            graphics.blit(handle.view(), handle.sampler(), x0, y0, x1, y1, u0, u1, v0, v1);
        }
    }

    private static void blitRegion(
            GuiGraphicsExtractor graphics,
            Identifier id,
            int x,
            int y,
            int u,
            int v,
            int w,
            int h,
            int uw,
            int vh,
            int texSize,
            int color
    ) {
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                id,
                x,
                y,
                (float) u,
                (float) v,
                w,
                h,
                uw,
                vh,
                texSize,
                texSize,
                color
        );
    }

    private static void blitFullTinted(
            GuiGraphicsExtractor graphics,
            Identifier id,
            int x,
            int y,
            int w,
            int h,
            int texW,
            int texH,
            int color
    ) {
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                id,
                x,
                y,
                0.0f,
                0.0f,
                w,
                h,
                texW,
                texH,
                texW,
                texH,
                color
        );
    }
}
