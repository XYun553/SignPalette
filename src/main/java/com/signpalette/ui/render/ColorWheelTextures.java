package com.signpalette.ui.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.signpalette.SignPaletteClient;
import com.signpalette.logic.ColorUtils;
import com.signpalette.logic.GradientEngine;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/**
 * Manages cached HiDPI {@link DynamicTexture} instances for:
 * <ul>
 *   <li><b>2D SV color box</b>: re-uploaded ONLY when hue changes or dimensions/scale change;
 *       dragging inside the SV box never triggers a GPU texture upload.</li>
 *   <li><b>1D Hue rainbow bar</b>: generated once per dimension/scale and reused until screen close.</li>
 *   <li><b>1D Horizontal gradient preview bar</b>: re-uploaded ONLY when start/end colors or dimensions/scale change.</li>
 * </ul>
 */
public final class ColorWheelTextures implements AutoCloseable {

    public record TextureHandle(Identifier id, int texWidth, int texHeight) {
    }

    private static final Identifier SV_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/sv_box");
    private static final Identifier HUE_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/hue_bar");
    private static final Identifier GRADIENT_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/gradient_bar");
    private static final float HUE_EPSILON = 0.05f;
    private static final double SV_CORNER_RADIUS = GlassRenderer.RADIUS_SWATCH;

    private final TextureManager textureManager;

    private DynamicTexture svTexture;
    private int svWidth;
    private int svHeight;
    private int svScale;
    private float lastUploadedHue = Float.NaN;

    private DynamicTexture hueTexture;
    private int hueWidth;
    private int hueHeight;
    private int hueScale;

    private DynamicTexture gradientTexture;
    private int gradWidth;
    private int gradHeight;
    private int gradScale;
    private int lastStartRgb = -1;
    private int lastEndRgb = -1;

    private boolean disposed;

    public ColorWheelTextures(TextureManager textureManager) {
        this.textureManager = textureManager;
    }

    /**
     * Ensures the SV 2D texture matches {@code (width, height, scale)} and {@code hue}, uploading only on change.
     */
    public TextureHandle getSvTexture(int width, int height, int guiScale, float hue) {
        if (disposed || width <= 0 || height <= 0) {
            return null;
        }
        // Cap SV pixel multiplier at 2x so hue-drag updates stay sub-millisecond while keeping smooth corners
        int scale = Math.max(1, Math.min(2, guiScale));
        int texW = width * scale;
        int texH = height * scale;
        float normalizedHue = ColorUtils.normalizeHue(hue);
        boolean sizeChanged = svTexture == null || svWidth != width || svHeight != height || svScale != scale;
        boolean hueChanged = Float.isNaN(lastUploadedHue) || Math.abs(normalizedHue - lastUploadedHue) > HUE_EPSILON;

        if (sizeChanged) {
            svWidth = width;
            svHeight = height;
            svScale = scale;
            NativeImage image = new NativeImage(texW, texH, true);
            fillSvPixels(image, texW, texH, SV_CORNER_RADIUS * scale, normalizedHue);
            svTexture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":sv_box", image);
            textureManager.register(SV_ID, svTexture);
            lastUploadedHue = normalizedHue;
        } else if (hueChanged) {
            NativeImage image = svTexture.getPixels();
            if (image != null && !image.isClosed()) {
                fillSvPixels(image, texW, texH, SV_CORNER_RADIUS * scale, normalizedHue);
                svTexture.upload();
                lastUploadedHue = normalizedHue;
            }
        }
        return new TextureHandle(SV_ID, texW, texH);
    }

    /**
     * Ensures the horizontal rainbow Hue bar texture exists for {@code (width, height, scale)}, uploading only once.
     */
    public TextureHandle getHueTexture(int width, int height, int guiScale) {
        if (disposed || width <= 0 || height <= 0) {
            return null;
        }
        int scale = Math.max(1, Math.min(4, guiScale));
        int texW = width * scale;
        int texH = height * scale;
        if (hueTexture == null || hueWidth != width || hueHeight != height || hueScale != scale) {
            hueWidth = width;
            hueHeight = height;
            hueScale = scale;
            NativeImage image = new NativeImage(texW, texH, true);
            fillHuePixels(image, texW, texH, scale);
            hueTexture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":hue_bar", image);
            textureManager.register(HUE_ID, hueTexture);
        }
        return new TextureHandle(HUE_ID, texW, texH);
    }

    /**
     * Ensures the horizontal linear gradient preview bar matches {@code (startRgb, endRgb)} and dimensions.
     * Re-uploads ONLY when either endpoint color or bar size/scale changes.
     */
    public TextureHandle getGradientTexture(int width, int height, int guiScale, int startRgb, int endRgb) {
        if (disposed || width <= 0 || height <= 0) {
            return null;
        }
        int sRgb = startRgb & 0x00FFFFFF;
        int eRgb = endRgb & 0x00FFFFFF;
        int scale = Math.max(1, Math.min(4, guiScale));
        int texW = width * scale;
        int texH = height * scale;
        boolean sizeChanged = gradientTexture == null || gradWidth != width || gradHeight != height || gradScale != scale;
        boolean colorChanged = sRgb != lastStartRgb || eRgb != lastEndRgb;

        if (sizeChanged) {
            gradWidth = width;
            gradHeight = height;
            gradScale = scale;
            NativeImage image = new NativeImage(texW, texH, true);
            fillGradientPixels(image, texW, texH, scale, sRgb, eRgb);
            gradientTexture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":gradient_bar", image);
            textureManager.register(GRADIENT_ID, gradientTexture);
            lastStartRgb = sRgb;
            lastEndRgb = eRgb;
        } else if (colorChanged) {
            NativeImage image = gradientTexture.getPixels();
            if (image != null && !image.isClosed()) {
                fillGradientPixels(image, texW, texH, scale, sRgb, eRgb);
                gradientTexture.upload();
                lastStartRgb = sRgb;
                lastEndRgb = eRgb;
            }
        }
        return new TextureHandle(GRADIENT_ID, texW, texH);
    }

    @Override
    public void close() {
        if (disposed) {
            return;
        }
        disposed = true;
        if (svTexture != null) {
            textureManager.release(SV_ID);
            svTexture = null;
        }
        if (hueTexture != null) {
            textureManager.release(HUE_ID);
            hueTexture = null;
        }
        if (gradientTexture != null) {
            textureManager.release(GRADIENT_ID);
            gradientTexture = null;
        }
        lastUploadedHue = Float.NaN;
        lastStartRgb = -1;
        lastEndRgb = -1;
    }

    private static void fillSvPixels(NativeImage image, int width, int height, double cornerRadiusPx, float hue) {
        int pure = ColorUtils.hsvToRgb(hue, 1.0f, 1.0f);
        float pr = ((pure >> 16) & 0xFF);
        float pg = ((pure >> 8) & 0xFF);
        float pb = (pure & 0xFF);

        double halfW = width * 0.5;
        double halfH = height * 0.5;
        double radius = Math.min(cornerRadiusPx, Math.min(halfW, halfH));
        float invW = width > 1 ? 1.0f / (width - 1) : 0.0f;
        float invH = height > 1 ? 1.0f / (height - 1) : 0.0f;

        for (int y = 0; y < height; y++) {
            float v = 1.0f - y * invH;
            double py = y + 0.5 - halfH;
            boolean nearVerticalCorner = y < radius + 1.5 || y >= height - radius - 1.5;

            for (int x = 0; x < width; x++) {
                float s = x * invW;
                int alpha = 255;
                if (nearVerticalCorner && (x < radius + 1.5 || x >= width - radius - 1.5)) {
                    double px = x + 0.5 - halfW;
                    double dist = GlassRenderer.roundedRectSdf(px, py, halfW, halfH, radius);
                    alpha = (int) Math.round(ColorUtils.clamp(0.5 - dist, 0.0, 1.0) * 255.0);
                }

                int r = Math.round(v * (255.0f + (pr - 255.0f) * s));
                int g = Math.round(v * (255.0f + (pg - 255.0f) * s));
                int b = Math.round(v * (255.0f + (pb - 255.0f) * s));
                image.setPixel(x, y, (alpha << 24) | (r << 16) | (g << 8) | b);
            }
        }
    }

    private static void fillHuePixels(NativeImage image, int width, int height, int scale) {
        int[] rowRgb = new int[width];
        float invW = width > 1 ? 1.0f / (width - 1) : 0.0f;
        for (int x = 0; x < width; x++) {
            rowRgb[x] = ColorUtils.hsvToRgb(x * invW * 360.0f, 1.0f, 1.0f);
        }
        writeRoundedHorizontalStrip(image, width, height, Math.min(4.0 * scale, height * 0.5), rowRgb);
    }

    private static void fillGradientPixels(NativeImage image, int width, int height, int scale, int startRgb, int endRgb) {
        int[] rowRgb = new int[width];
        double invW = width > 1 ? 1.0 / (width - 1) : 0.0;
        for (int x = 0; x < width; x++) {
            rowRgb[x] = GradientEngine.interpolateRgb(startRgb, endRgb, x * invW);
        }
        writeRoundedHorizontalStrip(image, width, height, Math.min(3.5 * scale, height * 0.5), rowRgb);
    }

    private static void writeRoundedHorizontalStrip(NativeImage image, int width, int height, double radius, int[] rowRgb) {
        double halfW = width * 0.5;
        double halfH = height * 0.5;
        for (int y = 0; y < height; y++) {
            double py = y + 0.5 - halfH;
            for (int x = 0; x < width; x++) {
                int alpha = 255;
                if (x < radius + 1.5 || x >= width - radius - 1.5) {
                    double px = x + 0.5 - halfW;
                    double dist = GlassRenderer.roundedRectSdf(px, py, halfW, halfH, radius);
                    alpha = (int) Math.round(ColorUtils.clamp(0.5 - dist, 0.0, 1.0) * 255.0);
                }
                image.setPixel(x, y, (alpha << 24) | rowRgb[x]);
            }
        }
    }
}
