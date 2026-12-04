package com.signpalette.ui.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.signpalette.SignPaletteClient;
import com.signpalette.logic.ColorUtils;
import com.signpalette.ui.PaletteLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Backend-agnostic (OpenGL & Vulkan safe) frosted-glass 2D renderer built strictly on
 * Minecraft 26.2's {@link GuiGraphicsExtractor} and cached {@link DynamicTexture} masks.
 * Zero raw OpenGL or {@code RenderSystem} calls; zero per-frame texture uploads.
 */
public final class GlassRenderer implements AutoCloseable {

    public static final int RADIUS_SWATCH = 4;
    public static final int RADIUS_RECENT = 3;
    public static final int RADIUS_CONTROL = 6;
    public static final int RADIUS_PILL = 9;
    public static final int RADIUS_PANEL = 10;

    private static final int SHADOW_PAD = 4;
    private static final int SLICE_CENTER = 4;
    private static final int CURSOR_SIZE = 13;
    private static final int THUMB_W = 9;
    private static final int THUMB_H = 14;

    public enum PanelSlot {
        LEFT_PANEL("left_panel"),
        RIGHT_PANEL("right_panel"),
        PREVIEW_BAR("preview_bar");

        final String key;

        PanelSlot(String key) {
            this.key = key;
        }
    }

    private record NineSliceMask(Identifier id, int corner, int texSize) {
    }

    private record CachedPanel(Identifier id, int width, int height, int radius) {
    }

    private final TextureManager textureManager;
    private final Map<Integer, NineSliceMask> fillMasks = new HashMap<>();
    private final Map<Integer, NineSliceMask> borderMasks = new HashMap<>();
    private final Map<PanelSlot, CachedPanel> panelCache = new EnumMap<>(PanelSlot.class);
    private final Set<Identifier> registeredIds = new HashSet<>();

    private Identifier pickerRingId;
    private Identifier pickerDotId;
    private Identifier hueThumbFrameId;
    private Identifier hueThumbFillId;
    private boolean disposed;

    public GlassRenderer(TextureManager textureManager) {
        this.textureManager = textureManager;
        initStaticMasks();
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
     * Draws a cached frosted-glass panel with soft drop shadow, vertical sheen, subtle grain,
     * and top-lit specular rim. Texture is rebuilt only when {@code (width, height, radius)} changes.
     */
    public void drawGlassPanel(GuiGraphicsExtractor graphics, PanelSlot slot, PaletteLayout.Rect rect, int radius) {
        if (disposed || rect.width() <= 0 || rect.height() <= 0) {
            return;
        }
        CachedPanel cached = panelCache.get(slot);
        if (cached == null || cached.width() != rect.width() || cached.height() != rect.height() || cached.radius() != radius) {
            cached = buildGlassPanelTexture(slot, rect.width(), rect.height(), radius);
            panelCache.put(slot, cached);
        }
        int texW = rect.width() + SHADOW_PAD * 2;
        int texH = rect.height() + SHADOW_PAD * 2;
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                cached.id(),
                rect.x() - SHADOW_PAD,
                rect.y() - SHADOW_PAD,
                0.0f,
                0.0f,
                texW,
                texH,
                texW,
                texH
        );
    }

    /**
     * Draws a smooth anti-aliased rounded filled rectangle using a pre-baked tintable 9-slice mask.
     */
    public void drawRoundedFill(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (disposed || width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        NineSliceMask mask = getOrCreateMask(fillMasks, radius, false);
        drawNineSlice(graphics, mask, x, y, width, height, argb);
    }

    /**
     * Draws a crisp 1px anti-aliased inner rounded border using a pre-baked tintable 9-slice mask.
     */
    public void drawRoundedBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (disposed || width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        NineSliceMask mask = getOrCreateMask(borderMasks, radius, true);
        drawNineSlice(graphics, mask, x, y, width, height, argb);
    }

    /**
     * Draws a rounded glass card with both fill and 1px inner border.
     */
    public void drawRoundedCard(
            GuiGraphicsExtractor graphics,
            PaletteLayout.Rect rect,
            int radius,
            int fillArgb,
            int borderArgb
    ) {
        drawRoundedFill(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, fillArgb);
        drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, borderArgb);
    }

    /**
     * Draws a color swatch with smooth rounded corners, subtle inner depth, and optional hover/selected ring.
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
        int displayRgb = rgb;
        if (pressAnim > 0.01f) {
            displayRgb = ColorUtils.lerpArgb(0xFF000000 | rgb, 0xFF000000, pressAnim * 0.16f) & 0x00FFFFFF;
        }
        // Subtle outer glow halo on hover or selected
        if (selected || hoverAnim > 0.02f) {
            int haloAlpha = selected ? 0x52 : Math.round(hoverAnim * 0x42);
            drawRoundedBorder(
                    graphics,
                    rect.x() - 1,
                    rect.y() - 1,
                    rect.width() + 2,
                    rect.height() + 2,
                    radius + 1,
                    (haloAlpha << 24) | 0xFFFFFF
            );
        }

        drawRoundedFill(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, ColorUtils.withAlpha(displayRgb, 0xFF));

        int baseBorder = ColorUtils.relativeLuminance(rgb) > 0.78 ? 0x44000000 : 0x28FFFFFF;
        int borderColor = selected
                ? 0xE6FFFFFF
                : ColorUtils.lerpArgb(baseBorder, 0xB8FFFFFF, hoverAnim);
        drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, borderColor);
    }

    /**
     * Draws a delicate tapered horizontal hairline divider inside a glass panel.
     */
    public void drawHairlineDivider(GuiGraphicsExtractor graphics, int x, int y, int width, int centerAlpha) {
        if (width <= 4) {
            return;
        }
        int fade = Math.min(18, width / 4);
        int midStart = x + fade;
        int midEnd = x + width - fade;
        if (midEnd > midStart) {
            graphics.fill(midStart, y, midEnd, y + 1, (centerAlpha << 24) | 0xFFFFFF);
        }
        int steps = Math.min(4, fade);
        if (steps > 0) {
            int seg = Math.max(1, fade / steps);
            for (int i = 0; i < steps; i++) {
                float t = (i + 0.5f) / steps;
                int alpha = Math.round(centerAlpha * t * t);
                int col = (alpha << 24) | 0xFFFFFF;
                int lx0 = x + i * seg;
                int lx1 = (i == steps - 1) ? midStart : Math.min(midStart, lx0 + seg);
                graphics.fill(lx0, y, lx1, y + 1, col);
                int rx1 = x + width - i * seg;
                int rx0 = (i == steps - 1) ? midEnd : Math.max(midEnd, rx1 - seg);
                graphics.fill(rx0, y, rx1, y + 1, col);
            }
        }
    }

    /**
     * Draws the double-ring anti-aliased SV color picker cursor centered at {@code (cx, cy)}.
     */
    public void drawPickerCursor(GuiGraphicsExtractor graphics, float cx, float cy, int pickedRgb) {
        if (disposed || pickerRingId == null || pickerDotId == null) {
            return;
        }
        int drawX = Math.round(cx - CURSOR_SIZE / 2.0f);
        int drawY = Math.round(cy - CURSOR_SIZE / 2.0f);
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                pickerDotId,
                drawX,
                drawY,
                0.0f,
                0.0f,
                CURSOR_SIZE,
                CURSOR_SIZE,
                CURSOR_SIZE,
                CURSOR_SIZE,
                ColorUtils.withAlpha(pickedRgb, 0xFF)
        );
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                pickerRingId,
                drawX,
                drawY,
                0.0f,
                0.0f,
                CURSOR_SIZE,
                CURSOR_SIZE,
                CURSOR_SIZE,
                CURSOR_SIZE
        );
    }

    /**
     * Draws the rounded capsule thumb for the horizontal hue slider, expanding subtly on hover/drag.
     */
    public void drawHueThumb(GuiGraphicsExtractor graphics, float cx, int barY, int barH, int pureHueRgb, float emphasis) {
        if (disposed || hueThumbFrameId == null || hueThumbFillId == null) {
            return;
        }
        int extraH = Math.round(emphasis * 2.0f);
        int drawW = THUMB_W;
        int drawH = Math.max(barH + 2, THUMB_H) + extraH;
        int drawX = Math.round(cx - drawW / 2.0f);
        int drawY = barY + (barH - drawH) / 2;

        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                hueThumbFillId,
                drawX,
                drawY,
                0.0f,
                0.0f,
                drawW,
                drawH,
                THUMB_W,
                THUMB_H,
                THUMB_W,
                THUMB_H,
                ColorUtils.withAlpha(pureHueRgb, 0xFF)
        );
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                hueThumbFrameId,
                drawX,
                drawY,
                0.0f,
                0.0f,
                drawW,
                drawH,
                THUMB_W,
                THUMB_H,
                THUMB_W,
                THUMB_H,
                0xFFFFFFFF
        );
    }

    /**
     * Computes exact signed distance from {@code (px, py)} to a centered rounded rectangle.
     */
    public static double roundedRectSdf(double px, double py, double halfW, double halfH, double radius) {
        double r = Math.min(radius, Math.min(halfW, halfH));
        double qx = Math.abs(px) - (halfW - r);
        double qy = Math.abs(py) - (halfH - r);
        double outside = Math.hypot(Math.max(qx, 0.0), Math.max(qy, 0.0));
        double inside = Math.min(Math.max(qx, qy), 0.0);
        return outside + inside - r;
    }

    @Override
    public void close() {
        if (disposed) {
            return;
        }
        disposed = true;
        for (Identifier id : registeredIds) {
            textureManager.release(id);
        }
        registeredIds.clear();
        fillMasks.clear();
        borderMasks.clear();
        panelCache.clear();
        pickerRingId = null;
        pickerDotId = null;
        hueThumbFrameId = null;
        hueThumbFillId = null;
    }

    private void initStaticMasks() {
        int[] radii = {RADIUS_RECENT, RADIUS_SWATCH, RADIUS_SWATCH + 1, RADIUS_CONTROL, RADIUS_PILL, RADIUS_PANEL};
        for (int r : radii) {
            getOrCreateMask(fillMasks, r, false);
            getOrCreateMask(borderMasks, r, true);
        }
        buildPickerCursorTextures();
        buildHueThumbTextures();
    }

    private NineSliceMask getOrCreateMask(Map<Integer, NineSliceMask> cache, int radius, boolean border) {
        int safeRadius = Math.max(1, radius);
        NineSliceMask existing = cache.get(safeRadius);
        if (existing != null) {
            return existing;
        }
        int corner = safeRadius + 1;
        int texSize = corner * 2 + SLICE_CENTER;
        double half = texSize * 0.5;

        NativeImage img = new NativeImage(texSize, texSize, true);
        for (int y = 0; y < texSize; y++) {
            double py = y + 0.5 - half;
            for (int x = 0; x < texSize; x++) {
                double px = x + 0.5 - half;
                double dist = roundedRectSdf(px, py, half, half, safeRadius);
                double cov = border
                        ? ColorUtils.clamp(0.5 - Math.abs(dist + 0.5), 0.0, 1.0)
                        : ColorUtils.clamp(0.5 - dist, 0.0, 1.0);
                int alpha = (int) Math.round(cov * 255.0);
                img.setPixel(x, y, (alpha << 24) | 0x00FFFFFF);
            }
        }

        String path = "dynamic/mask_" + (border ? "border_" : "fill_") + safeRadius;
        Identifier id = registerImage(path, img);
        NineSliceMask mask = new NineSliceMask(id, corner, texSize);
        cache.put(safeRadius, mask);
        return mask;
    }

    private void drawNineSlice(
            GuiGraphicsExtractor graphics,
            NineSliceMask mask,
            int x,
            int y,
            int width,
            int height,
            int argb
    ) {
        int c = mask.corner();
        int ts = mask.texSize();
        int cw = Math.min(c, width / 2);
        int ch = Math.min(c, height / 2);
        int midW = width - cw * 2;
        int midH = height - ch * 2;

        // Four corners (sampled directly without distortion)
        if (cw > 0 && ch > 0) {
            blitRegion(graphics, mask.id(), x, y, 0, 0, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, mask.id(), x + width - cw, y, ts - cw, 0, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, mask.id(), x, y + height - ch, 0, ts - ch, cw, ch, cw, ch, ts, argb);
            blitRegion(graphics, mask.id(), x + width - cw, y + height - ch, ts - cw, ts - ch, cw, ch, cw, ch, ts, argb);
        }

        // Top & bottom edges
        if (midW > 0 && ch > 0) {
            blitRegion(graphics, mask.id(), x + cw, y, c, 0, midW, ch, SLICE_CENTER, ch, ts, argb);
            blitRegion(graphics, mask.id(), x + cw, y + height - ch, c, ts - ch, midW, ch, SLICE_CENTER, ch, ts, argb);
        }

        // Left & right edges
        if (cw > 0 && midH > 0) {
            blitRegion(graphics, mask.id(), x, y + ch, 0, c, cw, midH, cw, SLICE_CENTER, ts, argb);
            blitRegion(graphics, mask.id(), x + width - cw, y + ch, ts - cw, c, cw, midH, cw, SLICE_CENTER, ts, argb);
        }

        // Interior center
        if (midW > 0 && midH > 0) {
            blitRegion(graphics, mask.id(), x + cw, y + ch, c, c, midW, midH, SLICE_CENTER, SLICE_CENTER, ts, argb);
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

    private CachedPanel buildGlassPanelTexture(PanelSlot slot, int width, int height, int radius) {
        int texW = width + SHADOW_PAD * 2;
        int texH = height + SHADOW_PAD * 2;
        double halfW = width * 0.5;
        double halfH = height * 0.5;
        double centerX = SHADOW_PAD + halfW;
        double centerY = SHADOW_PAD + halfH;

        NativeImage img = new NativeImage(texW, texH, true);
        for (int ty = 0; ty < texH; ty++) {
            double py = ty + 0.5 - centerY;
            double spy = py - 1.1; // Slight downward drop-shadow offset
            double normY = ColorUtils.clamp((ty - SHADOW_PAD + 0.5) / Math.max(1.0, height), 0.0, 1.0);

            for (int tx = 0; tx < texW; tx++) {
                double px = tx + 0.5 - centerX;
                double dist = roundedRectSdf(px, py, halfW, halfH, radius);

                // Soft outer drop shadow
                double sDist = roundedRectSdf(px, spy, halfW, halfH, radius);
                double shadowA = 0.0;
                if (sDist > -0.5) {
                    double sd = Math.max(0.0, sDist);
                    shadowA = Math.exp(-(sd * sd) / 5.4) * 0.30;
                }

                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = shadowA;

                // Frosted charcoal glass body
                double fillCov = ColorUtils.clamp(0.5 - dist, 0.0, 1.0);
                if (fillCov > 0.0) {
                    // Subtle vertical depth: #1B1E25 (top) -> #121419 (bottom)
                    double baseR = (27.0 + (18.0 - 27.0) * normY) / 255.0;
                    double baseG = (30.0 + (20.0 - 30.0) * normY) / 255.0;
                    double baseB = (37.0 + (25.0 - 37.0) * normY) / 255.0;
                    double baseA = (0xC6 + (0xBA - 0xC6) * normY) / 255.0;

                    // Subtle top liquid-glass sheen (top 28%)
                    if (normY < 0.28) {
                        double sheenT = 1.0 - normY / 0.28;
                        double sheen = sheenT * sheenT * 0.068;
                        baseR = Math.min(1.0, baseR + sheen);
                        baseG = Math.min(1.0, baseG + sheen * 1.02);
                        baseB = Math.min(1.0, baseB + sheen * 1.06);
                    }

                    // Micro-grain dither for tactile matte frost & banding prevention
                    double grain = microNoise(tx, ty) * (1.4 / 255.0);
                    baseR = ColorUtils.clamp(baseR + grain, 0.0, 1.0);
                    baseG = ColorUtils.clamp(baseG + grain, 0.0, 1.0);
                    baseB = ColorUtils.clamp(baseB + grain, 0.0, 1.0);

                    double fgA = baseA * fillCov;
                    double blendedA = fgA + outA * (1.0 - fgA);
                    if (blendedA > 1e-5) {
                        outR = (baseR * fgA + outR * outA * (1.0 - fgA)) / blendedA;
                        outG = (baseG * fgA + outG * outA * (1.0 - fgA)) / blendedA;
                        outB = (baseB * fgA + outB * outA * (1.0 - fgA)) / blendedA;
                        outA = blendedA;
                    }
                }

                // Delicate inner-top hairline shimmer just under the top specular rim
                if (normY < 0.14 && dist < -0.7 && dist > -2.1) {
                    double innerCov = ColorUtils.clamp(0.5 - Math.abs(dist + 1.5), 0.0, 1.0) * (1.0 - normY / 0.14);
                    double rimA = innerCov * 0.065;
                    outR = outR * (1.0 - rimA) + rimA;
                    outG = outG * (1.0 - rimA) + rimA;
                    outB = outB * (1.0 - rimA) + rimA;
                    outA = rimA + outA * (1.0 - rimA);
                }

                // 1px outer specular rim: bright top (0x46), gentle sides (0x21), subtle bottom (0x18)
                double borderCov = ColorUtils.clamp(0.5 - Math.abs(dist + 0.5), 0.0, 1.0);
                if (borderCov > 0.0) {
                    double topWeight = Math.pow(1.0 - normY, 2.2);
                    double rimAlpha = (0x18 + (0x46 - 0x18) * topWeight) / 255.0;
                    // Boost flat top edge & upper rounded shoulders slightly
                    if (py < -(halfH - radius - 1.0)) {
                        double shoulder = ColorUtils.clamp((-(halfH - radius - 1.0) - py) / Math.max(1.0, radius), 0.0, 1.0);
                        rimAlpha = Math.max(rimAlpha, (0x24 + (0x48 - 0x24) * shoulder) / 255.0);
                    }
                    double fgA = rimAlpha * borderCov;
                    double blendedA = fgA + outA * (1.0 - fgA);
                    if (blendedA > 1e-5) {
                        outR = (1.0 * fgA + outR * outA * (1.0 - fgA)) / blendedA;
                        outG = (1.0 * fgA + outG * outA * (1.0 - fgA)) / blendedA;
                        outB = (1.0 * fgA + outB * outA * (1.0 - fgA)) / blendedA;
                        outA = blendedA;
                    }
                }

                img.setPixel(tx, ty, packArgb(outA, outR, outG, outB));
            }
        }

        Identifier id = registerImage("dynamic/glass_" + slot.key, img);
        return new CachedPanel(id, width, height, radius);
    }

    private void buildPickerCursorTextures() {
        double center = CURSOR_SIZE * 0.5;
        NativeImage ring = new NativeImage(CURSOR_SIZE, CURSOR_SIZE, true);
        NativeImage dot = new NativeImage(CURSOR_SIZE, CURSOR_SIZE, true);

        for (int y = 0; y < CURSOR_SIZE; y++) {
            double dy = y + 0.5 - center;
            for (int x = 0; x < CURSOR_SIZE; x++) {
                double dx = x + 0.5 - center;
                double r = Math.hypot(dx, dy);

                // Inner tintable dot (radius <= 2.4)
                double dotCov = ColorUtils.clamp(2.55 - r, 0.0, 1.0);
                dot.setPixel(x, y, packArgb(dotCov, 1.0, 1.0, 1.0));

                // Dual-ring outline: soft shadow outside 4.8, outer white ring [3.2, 4.7], inner dark ring [2.2, 3.2]
                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = 0.0;

                if (r > 4.2 && r < 6.4) {
                    double sd = Math.max(0.0, r - 4.7);
                    outA = Math.exp(-(sd * sd) / 1.1) * 0.55;
                }

                // Crisp dark inner ring for contrast on bright white regions
                double innerDark = ColorUtils.clamp(0.65 - Math.abs(r - 2.75), 0.0, 1.0) * 0.85;
                if (innerDark > 0.0) {
                    outA = innerDark + outA * (1.0 - innerDark);
                }

                // Crisp pure-white outer ring for contrast on dark black regions
                double outerWhite = ColorUtils.clamp(0.85 - Math.abs(r - 4.0), 0.0, 1.0);
                if (outerWhite > 0.0) {
                    double blendedA = outerWhite + outA * (1.0 - outerWhite);
                    if (blendedA > 1e-5) {
                        outR = (outerWhite + outR * outA * (1.0 - outerWhite)) / blendedA;
                        outG = (outerWhite + outG * outA * (1.0 - outerWhite)) / blendedA;
                        outB = (outerWhite + outB * outA * (1.0 - outerWhite)) / blendedA;
                        outA = blendedA;
                    }
                }

                ring.setPixel(x, y, packArgb(outA, outR, outG, outB));
            }
        }

        this.pickerRingId = registerImage("dynamic/picker_ring", ring);
        this.pickerDotId = registerImage("dynamic/picker_dot", dot);
    }

    private void buildHueThumbTextures() {
        double cx = THUMB_W * 0.5;
        double cy = THUMB_H * 0.5;
        double halfW = THUMB_W * 0.5 - 1.0;
        double halfH = THUMB_H * 0.5 - 1.0;
        double radius = 2.6;

        NativeImage frame = new NativeImage(THUMB_W, THUMB_H, true);
        NativeImage fill = new NativeImage(THUMB_W, THUMB_H, true);

        for (int y = 0; y < THUMB_H; y++) {
            double py = y + 0.5 - cy;
            for (int x = 0; x < THUMB_W; x++) {
                double px = x + 0.5 - cx;
                double dist = roundedRectSdf(px, py, halfW, halfH, radius);

                double fillCov = ColorUtils.clamp(-1.0 - dist, 0.0, 1.0);
                fill.setPixel(x, y, packArgb(fillCov, 1.0, 1.0, 1.0));

                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = 0.0;

                if (dist > -0.3) {
                    double sd = Math.max(0.0, dist);
                    outA = Math.exp(-(sd * sd) / 0.85) * 0.52;
                }
                double whiteRim = ColorUtils.clamp(0.75 - Math.abs(dist + 0.55), 0.0, 1.0);
                if (whiteRim > 0.0) {
                    double blendedA = whiteRim + outA * (1.0 - whiteRim);
                    if (blendedA > 1e-5) {
                        outR = (whiteRim + outR * outA * (1.0 - whiteRim)) / blendedA;
                        outG = (whiteRim + outG * outA * (1.0 - whiteRim)) / blendedA;
                        outB = (whiteRim + outB * outA * (1.0 - whiteRim)) / blendedA;
                        outA = blendedA;
                    }
                }
                frame.setPixel(x, y, packArgb(outA, outR, outG, outB));
            }
        }

        this.hueThumbFrameId = registerImage("dynamic/hue_thumb_frame", frame);
        this.hueThumbFillId = registerImage("dynamic/hue_thumb_fill", fill);
    }

    private Identifier registerImage(String path, NativeImage image) {
        Identifier id = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, path);
        DynamicTexture texture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":" + path, image);
        textureManager.register(id, texture);
        registeredIds.add(id);
        return id;
    }

    private static double microNoise(int x, int y) {
        int n = x * 374761393 + y * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        n = n ^ (n >>> 16);
        return ((n & 0xFF) / 127.5) - 1.0;
    }

    private static int packArgb(double a, double r, double g, double b) {
        int ai = (int) Math.round(ColorUtils.clamp(a, 0.0, 1.0) * 255.0);
        int ri = (int) Math.round(ColorUtils.clamp(r, 0.0, 1.0) * 255.0);
        int gi = (int) Math.round(ColorUtils.clamp(g, 0.0, 1.0) * 255.0);
        int bi = (int) Math.round(ColorUtils.clamp(b, 0.0, 1.0) * 255.0);
        return (ai << 24) | (ri << 16) | (gi << 8) | bi;
    }
}
