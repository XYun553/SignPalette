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
 * Backend-agnostic (OpenGL &amp; Vulkan safe) liquid-frosted-glass 2D renderer built strictly on
 * Minecraft 26.2's {@link GuiGraphicsExtractor} and cached HiDPI {@link DynamicTexture} SDF masks.
 * <p>
 * Textures are generated at native physical pixel scale ({@code guiScale}, clamped to {@code 1..4})
 * so rounded corners, specular hairline rims, and picker cursors remain razor-smooth even under
 * default nearest-neighbor sampling at 2x/3x/4x GUI scales.
 * Zero raw OpenGL calls; zero per-frame GPU texture uploads.
 */
public final class GlassRenderer implements AutoCloseable {

    public static final int RADIUS_RECENT = 3;
    public static final int RADIUS_SWATCH = 4;
    public static final int RADIUS_CONTROL = 5;
    public static final int RADIUS_SEGMENT = 7;
    public static final int RADIUS_PILL = 9;
    public static final int RADIUS_PANEL = 10;

    private static final int SHADOW_PAD = 5;
    private static final int SLICE_CENTER = 4;
    private static final int CURSOR_SIZE = 13;
    private static final int THUMB_W = 8;
    private static final int THUMB_H = 13;

    public enum PanelSlot {
        LEFT_PANEL("left_panel"),
        RIGHT_PANEL("right_panel"),
        PREVIEW_BAR("preview_bar");

        final String key;

        PanelSlot(String key) {
            this.key = key;
        }
    }

    private record NineSliceMask(Identifier id, int cornerLogical, int texSizePx, int scale) {
    }

    private record CachedPanel(Identifier id, int width, int height, int radius, int scale) {
    }

    private final TextureManager textureManager;
    private final Map<Integer, NineSliceMask> fillMasks = new HashMap<>();
    private final Map<Integer, NineSliceMask> borderMasks = new HashMap<>();
    private final Map<Integer, NineSliceMask> topSheenMasks = new HashMap<>();
    private final Map<PanelSlot, CachedPanel> panelCache = new EnumMap<>(PanelSlot.class);
    private final Set<Identifier> registeredIds = new HashSet<>();

    private int pixelScale;
    private Identifier pickerRingId;
    private Identifier pickerDotId;
    private Identifier hueThumbFrameId;
    private Identifier hueThumbFillId;
    private boolean disposed;

    public GlassRenderer(TextureManager textureManager, int guiScale) {
        this.textureManager = textureManager;
        this.pixelScale = clampScale(guiScale);
        initStaticMasks();
    }

    /**
     * Rebuilds cached HiDPI SDF masks only if the window's GUI scale actually changed.
     */
    public void syncScale(int guiScale) {
        if (disposed) {
            return;
        }
        int next = clampScale(guiScale);
        if (next == this.pixelScale) {
            return;
        }
        releaseAllTextures();
        this.pixelScale = next;
        initStaticMasks();
    }

    public int getPixelScale() {
        return pixelScale;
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
     * Draws a cached liquid-frosted-glass panel with soft ambient drop shadow, airy translucent backdrop,
     * overhead specular sheen, subtle matte grain, and top-lit hairline rim.
     * Texture is rebuilt only when {@code (width, height, radius, scale)} changes.
     */
    public void drawGlassPanel(GuiGraphicsExtractor graphics, PanelSlot slot, PaletteLayout.Rect rect, int radius) {
        if (disposed || rect.isEmpty()) {
            return;
        }
        CachedPanel cached = panelCache.get(slot);
        if (cached == null
                || cached.width() != rect.width()
                || cached.height() != rect.height()
                || cached.radius() != radius
                || cached.scale() != pixelScale) {
            cached = buildGlassPanelTexture(slot, rect.width(), rect.height(), radius, pixelScale);
            panelCache.put(slot, cached);
        }
        int logicalW = rect.width() + SHADOW_PAD * 2;
        int logicalH = rect.height() + SHADOW_PAD * 2;
        int texW = logicalW * cached.scale();
        int texH = logicalH * cached.scale();
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                cached.id(),
                rect.x() - SHADOW_PAD,
                rect.y() - SHADOW_PAD,
                0.0f,
                0.0f,
                logicalW,
                logicalH,
                texW,
                texH,
                texW,
                texH,
                0xFFFFFFFF
        );
    }

    /**
     * Draws a smooth HiDPI anti-aliased rounded filled rectangle using a pre-baked tintable 9-slice mask.
     */
    public void drawRoundedFill(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (disposed || width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        NineSliceMask mask = getOrCreateMask(fillMasks, radius, MaskKind.FILL);
        drawNineSlice(graphics, mask, x, y, width, height, argb);
    }

    /**
     * Draws a crisp HiDPI anti-aliased inner rounded hairline border using a pre-baked tintable 9-slice mask.
     */
    public void drawRoundedBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (disposed || width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        NineSliceMask mask = getOrCreateMask(borderMasks, radius, MaskKind.BORDER);
        drawNineSlice(graphics, mask, x, y, width, height, argb);
    }

    /**
     * Draws a delicate top-lit specular glass border (brighter at top, fading softly along sides/bottom).
     */
    public void drawTopLitBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int argb) {
        if (disposed || width <= 0 || height <= 0 || ((argb >>> 24) & 0xFF) == 0) {
            return;
        }
        NineSliceMask mask = getOrCreateMask(topSheenMasks, radius, MaskKind.TOP_LIT_BORDER);
        drawNineSlice(graphics, mask, x, y, width, height, argb);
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
        drawRoundedFill(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, fillArgb);
        drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, borderArgb);
    }

    /**
     * Draws a refined, translucent liquid-glass button with subtle top highlight reflection,
     * smooth hover/press interpolation, and optional active or confirmed glow state.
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
        if (disposed || rect.isEmpty()) {
            return;
        }
        float h = enabled ? ColorUtils.clamp(hoverAnim, 0.0f, 1.0f) : 0.0f;
        float p = enabled ? ColorUtils.clamp(pressAnim, 0.0f, 1.0f) : 0.0f;
        float c = ColorUtils.clamp(confirmedGlow, 0.0f, 1.0f);

        // Soft outer luminous halo when active or freshly confirmed
        if (active || c > 0.02f) {
            int haloAlpha = Math.max(active ? 0x26 : 0, Math.round(c * 0x42));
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

        int fill = ColorUtils.lerpArgb(idleFill, hoverFill, h);
        if (c > 0.01f) {
            fill = ColorUtils.lerpArgb(fill, 0x34FFFFFF, c);
        }
        if (p > 0.01f) {
            fill = ColorUtils.lerpArgb(fill, 0x10080A0E, p * 0.65f);
        }
        drawRoundedFill(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, fill);

        // Delicate upper-half internal glass light reflection (adds depth without heavy gradients)
        if (enabled && rect.height() >= 10) {
            int sheenH = Math.max(4, rect.height() / 2);
            int sheenAlpha = active ? 0x14 : Math.round((subtle ? 0x07 : 0x0B) + h * 0x0A + c * 0x0C);
            drawRoundedFill(graphics, rect.x(), rect.y(), rect.width(), sheenH, radius, (sheenAlpha << 24) | 0xFFFFFF);
        }

        // Crisp 1px top-lit specular border
        int idleBorder = !enabled ? 0x14FFFFFF : (active ? 0xD9FFFFFF : (subtle ? 0x1BFFFFFF : 0x24FFFFFF));
        int hoverBorder = !enabled ? 0x14FFFFFF : (active ? 0xF2FFFFFF : (subtle ? 0x4EFFFFFF : 0x6AFFFFFF));
        int border = ColorUtils.lerpArgb(idleBorder, hoverBorder, h);
        if (c > 0.01f) {
            border = ColorUtils.lerpArgb(border, 0xE6FFFFFF, c);
        }
        if (active || c > 0.25f) {
            drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, border);
        } else {
            drawTopLitBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, border);
        }
    }

    /**
     * Draws a color swatch with smooth HiDPI rounded corners and optional hover/selected ring.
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
        if (disposed || rect.isEmpty()) {
            return;
        }
        int displayRgb = rgb & 0x00FFFFFF;
        if (pressAnim > 0.01f) {
            displayRgb = ColorUtils.lerpArgb(0xFF000000 | displayRgb, 0xFF000000, pressAnim * 0.16f) & 0x00FFFFFF;
        }

        if (selected || hoverAnim > 0.02f) {
            int haloAlpha = selected ? 0x54 : Math.round(hoverAnim * 0x3E);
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

        int baseBorder = ColorUtils.relativeLuminance(displayRgb) > 0.78 ? 0x3E000000 : 0x26FFFFFF;
        int borderColor = selected
                ? 0xEBFFFFFF
                : ColorUtils.lerpArgb(baseBorder, 0xBAFFFFFF, hoverAnim);
        drawRoundedBorder(graphics, rect.x(), rect.y(), rect.width(), rect.height(), radius, borderColor);
    }

    /**
     * Draws a delicate tapered horizontal hairline divider fading gracefully at both ends.
     */
    public void drawHairlineDivider(GuiGraphicsExtractor graphics, int x, int y, int width, int centerAlpha) {
        if (width <= 6) {
            return;
        }
        int fade = Math.min(24, width / 3);
        int midStart = x + fade;
        int midEnd = x + width - fade;
        if (midEnd > midStart) {
            graphics.fill(midStart, y, midEnd, y + 1, (centerAlpha << 24) | 0xFFFFFF);
        }
        int steps = Math.min(6, fade);
        if (steps > 0) {
            int seg = Math.max(1, fade / steps);
            for (int i = 0; i < steps; i++) {
                float t = (i + 0.5f) / steps;
                int alpha = Math.round(centerAlpha * t * t);
                if (alpha <= 0) {
                    continue;
                }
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
     * Draws the HiDPI double-ring anti-aliased SV color picker cursor centered at {@code (cx, cy)}.
     */
    public void drawPickerCursor(GuiGraphicsExtractor graphics, float cx, float cy, int pickedRgb) {
        if (disposed || pickerRingId == null || pickerDotId == null) {
            return;
        }
        int drawX = Math.round(cx - CURSOR_SIZE / 2.0f);
        int drawY = Math.round(cy - CURSOR_SIZE / 2.0f);
        int tex = CURSOR_SIZE * pixelScale;
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                pickerDotId,
                drawX,
                drawY,
                0.0f,
                0.0f,
                CURSOR_SIZE,
                CURSOR_SIZE,
                tex,
                tex,
                tex,
                tex,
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
                tex,
                tex,
                tex,
                tex,
                0xFFFFFFFF
        );
    }

    /**
     * Draws the HiDPI rounded capsule thumb for the horizontal hue slider, expanding subtly on hover/drag.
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
        int texW = THUMB_W * pixelScale;
        int texH = THUMB_H * pixelScale;

        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                hueThumbFillId,
                drawX,
                drawY,
                0.0f,
                0.0f,
                drawW,
                drawH,
                texW,
                texH,
                texW,
                texH,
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
                texW,
                texH,
                texW,
                texH,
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

    /**
     * Computes analytic inner-stroke coverage spanning {@code dist in [-thicknessPx, 0]} with 1px AA.
     */
    public static double innerStrokeCoverage(double distPx, double thicknessPx) {
        double outer = ColorUtils.clamp(0.5 - distPx, 0.0, 1.0);
        double inner = ColorUtils.clamp(distPx + thicknessPx + 0.5, 0.0, 1.0);
        return Math.min(outer, inner);
    }

    /**
     * Returns an aesthetically sleek physical rim width (thin hairline even at 3x/4x GUI Scale).
     */
    public static double rimThicknessPx(int scale) {
        return switch (scale) {
            case 1 -> 1.0;
            case 2 -> 1.35;
            case 3 -> 1.8;
            default -> 2.2;
        };
    }

    @Override
    public void close() {
        if (disposed) {
            return;
        }
        disposed = true;
        releaseAllTextures();
    }

    private void releaseAllTextures() {
        for (Identifier id : registeredIds) {
            textureManager.release(id);
        }
        registeredIds.clear();
        fillMasks.clear();
        borderMasks.clear();
        topSheenMasks.clear();
        panelCache.clear();
        pickerRingId = null;
        pickerDotId = null;
        hueThumbFrameId = null;
        hueThumbFillId = null;
    }

    private enum MaskKind {
        FILL("fill"),
        BORDER("border"),
        TOP_LIT_BORDER("toplit");

        final String suffix;

        MaskKind(String suffix) {
            this.suffix = suffix;
        }
    }

    private void initStaticMasks() {
        int[] radii = {RADIUS_RECENT, RADIUS_SWATCH, RADIUS_CONTROL, RADIUS_CONTROL + 1, RADIUS_SEGMENT, RADIUS_PILL};
        for (int r : radii) {
            getOrCreateMask(fillMasks, r, MaskKind.FILL);
            getOrCreateMask(borderMasks, r, MaskKind.BORDER);
        }
        getOrCreateMask(topSheenMasks, RADIUS_CONTROL, MaskKind.TOP_LIT_BORDER);
        getOrCreateMask(topSheenMasks, RADIUS_SEGMENT, MaskKind.TOP_LIT_BORDER);
        getOrCreateMask(topSheenMasks, RADIUS_PILL, MaskKind.TOP_LIT_BORDER);
        buildPickerCursorTextures();
        buildHueThumbTextures();
    }

    private NineSliceMask getOrCreateMask(Map<Integer, NineSliceMask> cache, int radius, MaskKind kind) {
        int safeRadius = Math.max(1, radius);
        NineSliceMask existing = cache.get(safeRadius);
        if (existing != null && existing.scale() == pixelScale) {
            return existing;
        }

        int s = pixelScale;
        int cornerLogical = safeRadius + 1;
        int texLogical = cornerLogical * 2 + SLICE_CENTER;
        int texPx = texLogical * s;
        double halfPx = texPx * 0.5;
        double rPx = safeRadius * (double) s;
        double rimPx = rimThicknessPx(s);

        NativeImage img = new NativeImage(texPx, texPx, true);
        for (int y = 0; y < texPx; y++) {
            double py = y + 0.5 - halfPx;
            double normY = (y + 0.5) / texPx;
            for (int x = 0; x < texPx; x++) {
                double px = x + 0.5 - halfPx;
                double dist = roundedRectSdf(px, py, halfPx, halfPx, rPx);
                double cov = switch (kind) {
                    case FILL -> ColorUtils.clamp(0.5 - dist, 0.0, 1.0);
                    case BORDER -> innerStrokeCoverage(dist, rimPx);
                    case TOP_LIT_BORDER -> {
                        double c = innerStrokeCoverage(dist, rimPx);
                        // Bright top (1.0), soft mid-sides (0.62), understated bottom (0.48)
                        double weight = 0.48 + 0.52 * Math.pow(1.0 - normY, 1.65);
                        yield c * weight;
                    }
                };
                int alpha = (int) Math.round(ColorUtils.clamp(cov, 0.0, 1.0) * 255.0);
                img.setPixel(x, y, (alpha << 24) | 0x00FFFFFF);
            }
        }

        String path = "dynamic/mask_" + kind.suffix + "_" + safeRadius;
        Identifier id = registerImage(path, img);
        NineSliceMask mask = new NineSliceMask(id, cornerLogical, texPx, s);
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
        int s = mask.scale();
        int c = mask.cornerLogical();
        int ts = mask.texSizePx();
        int cw = Math.min(c, width / 2);
        int ch = Math.min(c, height / 2);
        int midW = width - cw * 2;
        int midH = height - ch * 2;

        int cwPx = cw * s;
        int chPx = ch * s;
        int cPx = c * s;
        int centerPx = SLICE_CENTER * s;

        if (cw > 0 && ch > 0) {
            blitRegion(graphics, mask.id(), x, y, 0, 0, cw, ch, cwPx, chPx, ts, argb);
            blitRegion(graphics, mask.id(), x + width - cw, y, ts - cwPx, 0, cw, ch, cwPx, chPx, ts, argb);
            blitRegion(graphics, mask.id(), x, y + height - ch, 0, ts - chPx, cw, ch, cwPx, chPx, ts, argb);
            blitRegion(graphics, mask.id(), x + width - cw, y + height - ch, ts - cwPx, ts - chPx, cw, ch, cwPx, chPx, ts, argb);
        }
        if (midW > 0 && ch > 0) {
            blitRegion(graphics, mask.id(), x + cw, y, cPx, 0, midW, ch, centerPx, chPx, ts, argb);
            blitRegion(graphics, mask.id(), x + cw, y + height - ch, cPx, ts - chPx, midW, ch, centerPx, chPx, ts, argb);
        }
        if (cw > 0 && midH > 0) {
            blitRegion(graphics, mask.id(), x, y + ch, 0, cPx, cw, midH, cwPx, centerPx, ts, argb);
            blitRegion(graphics, mask.id(), x + width - cw, y + ch, ts - cwPx, cPx, cw, midH, cwPx, centerPx, ts, argb);
        }
        if (midW > 0 && midH > 0) {
            blitRegion(graphics, mask.id(), x + cw, y + ch, cPx, cPx, midW, midH, centerPx, centerPx, ts, argb);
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

    private CachedPanel buildGlassPanelTexture(PanelSlot slot, int width, int height, int radius, int s) {
        int logicalW = width + SHADOW_PAD * 2;
        int logicalH = height + SHADOW_PAD * 2;
        int texW = logicalW * s;
        int texH = logicalH * s;

        double padPx = SHADOW_PAD * (double) s;
        double halfW = width * 0.5 * s;
        double halfH = height * 0.5 * s;
        double rPx = radius * (double) s;
        double centerX = padPx + halfW;
        double centerY = padPx + halfH;
        double rimPx = rimThicknessPx(s);
        double shadowSigmaSq = 7.2 * s * s;
        double shadowOffsetY = 1.35 * s;

        double fastInnerX = halfW - rPx - rimPx - 3.0;
        double fastInnerY = halfH - rPx - rimPx - 3.0;

        NativeImage img = new NativeImage(texW, texH, true);
        for (int ty = 0; ty < texH; ty++) {
            double py = ty + 0.5 - centerY;
            double spy = py - shadowOffsetY;
            double normY = ColorUtils.clamp((ty + 0.5 - padPx) / Math.max(1.0, height * (double) s), 0.0, 1.0);
            boolean insideFastY = Math.abs(py) < fastInnerY;

            // Subtle airy translucent smoked-glass vertical gradient (neutral slate-charcoal, zero neon)
            double rowR = (28.0 + (15.0 - 28.0) * normY) / 255.0;
            double rowG = (31.0 + (17.0 - 31.0) * normY) / 255.0;
            double rowB = (36.0 + (22.0 - 36.0) * normY) / 255.0;
            double rowA = (0xAD + (0xB6 - 0xAD) * Math.pow(normY, 1.4)) / 255.0;

            double topSheen = 0.0;
            if (normY < 0.34) {
                double st = 1.0 - normY / 0.34;
                topSheen = st * st * 0.072;
            }
            // Very slight upward light bounce near bottom edge for liquid-glass depth
            double bottomBounce = 0.0;
            if (normY > 0.84) {
                double bt = (normY - 0.84) / 0.16;
                bottomBounce = bt * bt * 0.018;
            }

            for (int tx = 0; tx < texW; tx++) {
                double px = tx + 0.5 - centerX;
                double normX = ColorUtils.clamp((tx + 0.5 - padPx) / Math.max(1.0, width * (double) s), 0.0, 1.0);
                double horizFocus = 1.0 - 0.35 * Math.pow((normX - 0.5) * 2.0, 2.0);
                double grain = microNoise(tx, ty) * (1.25 / 255.0);

                // Fast path for deep interior pixels (avoids redundant SDF hypot)
                if (insideFastY && Math.abs(px) < fastInnerX) {
                    double glz = topSheen * horizFocus + bottomBounce;
                    img.setPixel(tx, ty, packArgb(rowA, rowR + glz + grain, rowG + glz + grain, rowB + glz * 1.03 + grain));
                    continue;
                }

                double dist = roundedRectSdf(px, py, halfW, halfH, rPx);

                // Soft ambient drop shadow
                double shadowA = 0.0;
                double sDist = roundedRectSdf(px, spy, halfW, halfH, rPx);
                if (sDist > -0.5) {
                    double sd = Math.max(0.0, sDist);
                    shadowA = Math.exp(-(sd * sd) / shadowSigmaSq) * 0.27;
                }

                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = shadowA;

                // Glass body fill
                double fillCov = ColorUtils.clamp(0.5 - dist, 0.0, 1.0);
                if (fillCov > 0.0) {
                    double glz = topSheen * horizFocus + bottomBounce;
                    double baseR = ColorUtils.clamp(rowR + glz + grain, 0.0, 1.0);
                    double baseG = ColorUtils.clamp(rowG + glz + grain, 0.0, 1.0);
                    double baseB = ColorUtils.clamp(rowB + glz * 1.03 + grain, 0.0, 1.0);

                    double fgA = rowA * fillCov;
                    double blendedA = fgA + outA * (1.0 - fgA);
                    if (blendedA > 1e-5) {
                        outR = (baseR * fgA + outR * outA * (1.0 - fgA)) / blendedA;
                        outG = (baseG * fgA + outG * outA * (1.0 - fgA)) / blendedA;
                        outB = (baseB * fgA + outB * outA * (1.0 - fgA)) / blendedA;
                        outA = blendedA;
                    }
                }

                // Subtle inner-top refraction shimmer just inside the top specular rim
                if (normY < 0.16 && dist < -rimPx * 0.6 && dist > -(rimPx + 2.2 * s)) {
                    double innerBand = innerStrokeCoverage(dist + rimPx, Math.max(1.0, s * 0.85));
                    double rimA = innerBand * (1.0 - normY / 0.16) * horizFocus * 0.085;
                    if (rimA > 0.0) {
                        double blendedA = rimA + outA * (1.0 - rimA);
                        outR = (rimA + outR * outA * (1.0 - rimA)) / blendedA;
                        outG = (rimA + outG * outA * (1.0 - rimA)) / blendedA;
                        outB = (rimA + outB * outA * (1.0 - rimA)) / blendedA;
                        outA = blendedA;
                    }
                }

                // Crisp top-lit outer specular rim: clear bright top (0x58), gentle sides (0x22), soft bottom (0x17)
                double borderCov = innerStrokeCoverage(dist, rimPx);
                if (borderCov > 0.0) {
                    double topWeight = Math.pow(1.0 - normY, 2.0);
                    double rimAlpha = (0x17 + (0x52 - 0x17) * topWeight) / 255.0;
                    if (py < -(halfH - rPx - s)) {
                        double shoulder = ColorUtils.clamp((-(halfH - rPx - s) - py) / Math.max(1.0, rPx), 0.0, 1.0);
                        double topSpec = (0x26 + (0x5C - 0x26) * shoulder) * (0.85 + 0.15 * horizFocus) / 255.0;
                        rimAlpha = Math.max(rimAlpha, topSpec);
                    }
                    double fgA = rimAlpha * borderCov;
                    double blendedA = fgA + outA * (1.0 - fgA);
                    if (blendedA > 1e-5) {
                        outR = (fgA + outR * outA * (1.0 - fgA)) / blendedA;
                        outG = (fgA + outG * outA * (1.0 - fgA)) / blendedA;
                        outB = (fgA + outB * outA * (1.0 - fgA)) / blendedA;
                        outA = blendedA;
                    }
                }

                img.setPixel(tx, ty, packArgb(outA, outR, outG, outB));
            }
        }

        Identifier id = registerImage("dynamic/glass_" + slot.key, img);
        return new CachedPanel(id, width, height, radius, s);
    }

    private void buildPickerCursorTextures() {
        int s = pixelScale;
        int sizePx = CURSOR_SIZE * s;
        double center = sizePx * 0.5;
        NativeImage ring = new NativeImage(sizePx, sizePx, true);
        NativeImage dot = new NativeImage(sizePx, sizePx, true);

        for (int y = 0; y < sizePx; y++) {
            double dy = (y + 0.5 - center) / s;
            for (int x = 0; x < sizePx; x++) {
                double dx = (x + 0.5 - center) / s;
                double r = Math.hypot(dx, dy);
                double aa = 1.0 / s;

                // Inner tintable live-color dot (radius <= 2.35 logical px)
                double dotCov = ColorUtils.clamp((2.45 - r) / aa + 0.5, 0.0, 1.0);
                dot.setPixel(x, y, packArgb(dotCov, 1.0, 1.0, 1.0));

                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = 0.0;

                // Soft dark drop halo outside white ring
                if (r > 4.2 && r < 6.4) {
                    double sd = Math.max(0.0, r - 4.7);
                    outA = Math.exp(-(sd * sd) / 1.0) * 0.52;
                }

                // Crisp dark inner ring [2.25, 3.05] for contrast on pure white
                double innerDark = bandCoverage(r, 2.25, 3.05, aa) * 0.88;
                if (innerDark > 0.0) {
                    outA = innerDark + outA * (1.0 - innerDark);
                }

                // Crisp pure-white outer ring [3.05, 4.55] for contrast on pure black
                double outerWhite = bandCoverage(r, 3.05, 4.55, aa);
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
        int s = pixelScale;
        int wPx = THUMB_W * s;
        int hPx = THUMB_H * s;
        double cx = wPx * 0.5;
        double cy = hPx * 0.5;
        double halfW = (THUMB_W * 0.5 - 1.1) * s;
        double halfH = (THUMB_H * 0.5 - 1.1) * s;
        double rPx = 2.6 * s;
        double strokePx = Math.max(1.2, 1.15 * s);

        NativeImage frame = new NativeImage(wPx, hPx, true);
        NativeImage fill = new NativeImage(wPx, hPx, true);

        for (int y = 0; y < hPx; y++) {
            double py = y + 0.5 - cy;
            for (int x = 0; x < wPx; x++) {
                double px = x + 0.5 - cx;
                double dist = roundedRectSdf(px, py, halfW, halfH, rPx);

                double fillCov = ColorUtils.clamp(0.5 - (dist + strokePx * 0.75), 0.0, 1.0);
                fill.setPixel(x, y, packArgb(fillCov, 1.0, 1.0, 1.0));

                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = 0.0;

                if (dist > -0.5) {
                    double sd = Math.max(0.0, dist) / s;
                    outA = Math.exp(-(sd * sd) / 0.78) * 0.52;
                }
                double whiteRim = innerStrokeCoverage(dist, strokePx);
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

    private static double bandCoverage(double r, double innerR, double outerR, double aa) {
        double lo = ColorUtils.clamp((r - innerR) / aa + 0.5, 0.0, 1.0);
        double hi = ColorUtils.clamp((outerR - r) / aa + 0.5, 0.0, 1.0);
        return Math.min(lo, hi);
    }

    private Identifier registerImage(String path, NativeImage image) {
        Identifier id = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, path);
        DynamicTexture texture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":" + path, image);
        textureManager.register(id, texture);
        registeredIds.add(id);
        return id;
    }

    private static int clampScale(int guiScale) {
        return Math.max(1, Math.min(4, guiScale));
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
