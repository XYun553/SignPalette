package com.signpalette.ui.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.signpalette.SignPaletteClient;
import com.signpalette.logic.ColorUtils;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/**
 * Manages cached {@link DynamicTexture} instances for the 2D SV color box and 1D Hue rainbow bar.
 * <ul>
 *   <li>Hue texture is generated once per dimension and reused until the screen closes.</li>
 *   <li>SV texture is re-uploaded ONLY when the hue actually changes (or dimensions resize);
 *       dragging inside the SV box never triggers a GPU texture upload.</li>
 * </ul>
 */
public final class ColorWheelTextures implements AutoCloseable {

    private static final Identifier SV_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/sv_box");
    private static final Identifier HUE_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/hue_bar");
    private static final float HUE_EPSILON = 0.05f;
    private static final double SV_CORNER_RADIUS = 4.0;

    private final TextureManager textureManager;

    private DynamicTexture svTexture;
    private int svWidth;
    private int svHeight;
    private float lastUploadedHue = Float.NaN;

    private DynamicTexture hueTexture;
    private int hueWidth;
    private int hueHeight;
    private boolean disposed;

    public ColorWheelTextures(TextureManager textureManager) {
        this.textureManager = textureManager;
    }

    /**
     * Ensures the SV 2D texture matches {@code (width, height)} and {@code hue}, uploading only on change.
     */
    public Identifier getSvTexture(int width, int height, float hue) {
        if (disposed || width <= 0 || height <= 0) {
            return null;
        }
        float normalizedHue = ColorUtils.normalizeHue(hue);
        boolean sizeChanged = svTexture == null || svWidth != width || svHeight != height;
        boolean hueChanged = Float.isNaN(lastUploadedHue) || Math.abs(normalizedHue - lastUploadedHue) > HUE_EPSILON;

        if (sizeChanged) {
            svWidth = width;
            svHeight = height;
            NativeImage image = new NativeImage(width, height, true);
            fillSvPixels(image, width, height, normalizedHue);
            // Constructor uploads the initial NativeImage once
            svTexture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":sv_box", image);
            textureManager.register(SV_ID, svTexture);
            lastUploadedHue = normalizedHue;
        } else if (hueChanged) {
            NativeImage image = svTexture.getPixels();
            if (image != null && !image.isClosed()) {
                fillSvPixels(image, width, height, normalizedHue);
                svTexture.upload();
                lastUploadedHue = normalizedHue;
            }
        }
        return SV_ID;
    }

    /**
     * Ensures the horizontal rainbow Hue bar texture exists for {@code (width, height)}, uploading only once.
     */
    public Identifier getHueTexture(int width, int height) {
        if (disposed || width <= 0 || height <= 0) {
            return null;
        }
        if (hueTexture == null || hueWidth != width || hueHeight != height) {
            hueWidth = width;
            hueHeight = height;
            NativeImage image = new NativeImage(width, height, true);
            fillHuePixels(image, width, height);
            hueTexture = new DynamicTexture(() -> SignPaletteClient.MOD_ID + ":hue_bar", image);
            textureManager.register(HUE_ID, hueTexture);
        }
        return HUE_ID;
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
        lastUploadedHue = Float.NaN;
    }

    private static void fillSvPixels(NativeImage image, int width, int height, float hue) {
        // Precompute pure hue RGB components once for fast bilinear SV interpolation
        int pure = ColorUtils.hsvToRgb(hue, 1.0f, 1.0f);
        float pr = ((pure >> 16) & 0xFF);
        float pg = ((pure >> 8) & 0xFF);
        float pb = (pure & 0xFF);

        double halfW = width * 0.5;
        double halfH = height * 0.5;
        double radius = Math.min(SV_CORNER_RADIUS, Math.min(halfW, halfH));
        float invW = width > 1 ? 1.0f / (width - 1) : 0.0f;
        float invH = height > 1 ? 1.0f / (height - 1) : 0.0f;

        for (int y = 0; y < height; y++) {
            float v = 1.0f - y * invH;
            double py = y + 0.5 - halfH;
            boolean nearVerticalCorner = y < radius + 1 || y >= height - radius - 1;

            for (int x = 0; x < width; x++) {
                float s = x * invW;
                int alpha = 255;
                if (nearVerticalCorner && (x < radius + 1 || x >= width - radius - 1)) {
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

    private static void fillHuePixels(NativeImage image, int width, int height) {
        double halfW = width * 0.5;
        double halfH = height * 0.5;
        double radius = Math.min(4.0, halfH);
        float invW = width > 1 ? 1.0f / (width - 1) : 0.0f;

        int[] rowRgb = new int[width];
        for (int x = 0; x < width; x++) {
            rowRgb[x] = ColorUtils.hsvToRgb(x * invW * 360.0f, 1.0f, 1.0f);
        }

        for (int y = 0; y < height; y++) {
            double py = y + 0.5 - halfH;
            for (int x = 0; x < width; x++) {
                int alpha = 255;
                if (x < radius + 1 || x >= width - radius - 1) {
                    double px = x + 0.5 - halfW;
                    double dist = GlassRenderer.roundedRectSdf(px, py, halfW, halfH, radius);
                    alpha = (int) Math.round(ColorUtils.clamp(0.5 - dist, 0.0, 1.0) * 255.0);
                }
                image.setPixel(x, y, (alpha << 24) | rowRgb[x]);
            }
        }
    }
}
