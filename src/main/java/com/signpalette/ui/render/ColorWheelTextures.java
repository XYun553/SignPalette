package com.signpalette.ui.render;

import net.minecraft.client.renderer.texture.TextureManager;

/**
 * Lightweight, non-owning facade delegating color-wheel dynamic textures to the global persistent
 * {@link PaletteTextureCache} singleton:
 * <ul>
 *   <li><b>2D SV color box</b>: fixed {@code 64×64} with linear filtering; re-uploaded in-place only when
 *       {@code |Δhue| > 0.001f}. Dragging SV triggers zero uploads and zero allocations.</li>
 *   <li><b>1D Hue rainbow bar</b>: fixed {@code 128×1} with linear filtering; uploaded once per client session.</li>
 *   <li><b>1D Horizontal gradient bar</b>: fixed {@code 64×1} with linear filtering; re-uploaded in-place only when
 *       {@code startRgb} or {@code endRgb} changes.</li>
 * </ul>
 * Never destroys GPU resources when a sign edit screen closes.
 */
public final class ColorWheelTextures {

    private final TextureManager textureManager;
    private final PaletteTextureCache cache;

    public ColorWheelTextures(TextureManager textureManager) {
        this.textureManager = textureManager;
        this.cache = PaletteTextureCache.getInstance();
    }

    /**
     * Returns the persistent {@code 64×64} SV color box texture handle (zero allocations on cache hit).
     */
    public PaletteTextureCache.DynamicHandle getSvTexture(float hue) {
        return cache.getSvHandle(textureManager, hue);
    }

    /**
     * Returns the persistent {@code 128×1} Hue rainbow texture handle (zero allocations).
     */
    public PaletteTextureCache.DynamicHandle getHueTexture() {
        return cache.getHueHandle(textureManager);
    }

    /**
     * Returns the persistent {@code 64×1} linear gradient preview handle (zero allocations on cache hit).
     */
    public PaletteTextureCache.DynamicHandle getGradientTexture(int startRgb, int endRgb) {
        return cache.getGradientHandle(textureManager, startRgb, endRgb);
    }
}
