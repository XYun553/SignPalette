package com.signpalette.ui.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.signpalette.SignPaletteClient;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Global client-lifetime persistent singleton managing all procedural {@link DynamicTexture} instances.
 * <p>
 * Textures are intentionally <strong>never</strong> released when closing {@code AbstractSignEditScreen};
 * they are created once on first sign open (~9.2K pixels / ~37 KB total VRAM) and reused across every
 * subsequent sign edit session with zero texture creation, zero {@link NativeImage} allocations, and zero
 * redundant uploads. Resources are only released on client shutdown or an explicit {@link #releaseAll()} call.
 * <p>
 * Uses Minecraft 26.3's backend-agnostic RenderPearl {@code SamplerCache#getClampToEdge(FilterMode.LINEAR)}
 * so both OpenGL and Vulkan backends get silky bilinear smoothing with zero raw OpenGL calls.
 */
public final class PaletteTextureCache {

    public record NineSliceMask(Identifier id, int radius, int corner, int texSize) {
    }

    public record DynamicHandle(Identifier id, GpuTextureView view, GpuSampler sampler, int width, int height) {
    }

    private static final PaletteTextureCache INSTANCE = new PaletteTextureCache();

    private static final Identifier HUE_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/hue_bar_128x1");
    private static final Identifier SV_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/sv_box_64x64");
    private static final Identifier GRADIENT_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/gradient_bar_64x1");
    private static final Identifier SHADOW_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/panel_shadow_9slice");
    private static final Identifier HAIRLINE_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/hairline_64x1");
    private static final Identifier PICKER_RING_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/picker_ring");
    private static final Identifier PICKER_DOT_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/picker_dot");
    private static final Identifier HUE_THUMB_FRAME_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/hue_thumb_frame");
    private static final Identifier HUE_THUMB_FILL_ID = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/hue_thumb_fill");

    private final NineSliceMask[] fillMasks = new NineSliceMask[PaletteTextureMath.PREBAKED_RADII.length];
    private final NineSliceMask[] borderMasks = new NineSliceMask[PaletteTextureMath.PREBAKED_RADII.length];
    private final List<Identifier> registeredIds = new ArrayList<>(18);

    // Reusable scratch buffers (zero heap allocation on hue/gradient updates)
    private final int[] svScratch = new int[PaletteTextureMath.SV_TEX_SIZE * PaletteTextureMath.SV_TEX_SIZE];
    private final int[] hueScratch = new int[PaletteTextureMath.HUE_TEX_WIDTH];
    private final int[] gradientScratch = new int[PaletteTextureMath.GRADIENT_TEX_WIDTH];

    private final PaletteTextureMath.SvCacheState svState = new PaletteTextureMath.SvCacheState();
    private final PaletteTextureMath.HueCacheState hueState = new PaletteTextureMath.HueCacheState();
    private final PaletteTextureMath.GradientCacheState gradientState = new PaletteTextureMath.GradientCacheState();

    private TextureManager boundTextureManager;
    private boolean staticInitialized;

    private NineSliceMask shadowMask;
    private LinearDynamicTexture hueTexture;
    private DynamicHandle hueHandle;
    private LinearDynamicTexture svTexture;
    private DynamicHandle svHandle;
    private LinearDynamicTexture gradientTexture;
    private DynamicHandle gradientHandle;

    private int staticInitCount;
    private long lastStaticInitNanos;

    private PaletteTextureCache() {
    }

    public static PaletteTextureCache getInstance() {
        return INSTANCE;
    }

    /**
     * Ensures all tiny pure-white 9-slice shape masks, shadow, hairline, cursor, thumb, and the 128×1 Hue strip
     * are initialized and registered on {@code textureManager}. Subsequent calls are an O(1) field check.
     */
    public void ensureStaticInitialized(TextureManager textureManager) {
        if (textureManager == null) {
            return;
        }
        if (staticInitialized && boundTextureManager == textureManager && isHueTextureAlive()) {
            return;
        }
        if (boundTextureManager != null && boundTextureManager != textureManager) {
            releaseAll();
        }
        long startNanos = System.nanoTime();
        this.boundTextureManager = textureManager;

        int maxMaskSize = PaletteTextureMath.nineSliceTexSize(
                PaletteTextureMath.PREBAKED_RADII[PaletteTextureMath.PREBAKED_RADII.length - 1]
        );
        int[] maskBuf = new int[maxMaskSize * maxMaskSize];

        for (int i = 0; i < PaletteTextureMath.PREBAKED_RADII.length; i++) {
            int r = PaletteTextureMath.PREBAKED_RADII[i];
            int size = PaletteTextureMath.nineSliceTexSize(r);
            int corner = PaletteTextureMath.nineSliceCorner(r);

            PaletteTextureMath.fillNineSliceSolid(maskBuf, r);
            Identifier fillId = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/mask_fill_r" + r);
            registerLinearTexture(textureManager, fillId, size, size, maskBuf);
            fillMasks[i] = new NineSliceMask(fillId, r, corner, size);

            PaletteTextureMath.fillNineSliceBorder(maskBuf, r);
            Identifier borderId = Identifier.fromNamespaceAndPath(SignPaletteClient.MOD_ID, "dynamic/mask_border_r" + r);
            registerLinearTexture(textureManager, borderId, size, size, maskBuf);
            borderMasks[i] = new NineSliceMask(borderId, r, corner, size);
        }

        int[] shadowBuf = new int[PaletteTextureMath.SHADOW_TEX_SIZE * PaletteTextureMath.SHADOW_TEX_SIZE];
        PaletteTextureMath.fillPanelShadowMask(shadowBuf);
        registerLinearTexture(textureManager, SHADOW_ID, PaletteTextureMath.SHADOW_TEX_SIZE, PaletteTextureMath.SHADOW_TEX_SIZE, shadowBuf);
        shadowMask = new NineSliceMask(SHADOW_ID, PaletteTextureMath.SHADOW_RADIUS, PaletteTextureMath.SHADOW_CORNER, PaletteTextureMath.SHADOW_TEX_SIZE);

        int[] hairlineBuf = new int[PaletteTextureMath.HAIRLINE_TEX_WIDTH];
        PaletteTextureMath.fillTaperedHairline(hairlineBuf, PaletteTextureMath.HAIRLINE_TEX_WIDTH);
        registerLinearTexture(textureManager, HAIRLINE_ID, PaletteTextureMath.HAIRLINE_TEX_WIDTH, PaletteTextureMath.HAIRLINE_TEX_HEIGHT, hairlineBuf);

        int cursorPx = PaletteTextureMath.CURSOR_LOGICAL_SIZE * PaletteTextureMath.CURSOR_SUPERSAMPLE;
        int[] ringBuf = new int[cursorPx * cursorPx];
        int[] dotBuf = new int[cursorPx * cursorPx];
        PaletteTextureMath.fillPickerCursor(ringBuf, dotBuf);
        registerLinearTexture(textureManager, PICKER_RING_ID, cursorPx, cursorPx, ringBuf);
        registerLinearTexture(textureManager, PICKER_DOT_ID, cursorPx, cursorPx, dotBuf);

        int thumbW = PaletteTextureMath.THUMB_LOGICAL_W * PaletteTextureMath.THUMB_SUPERSAMPLE;
        int thumbH = PaletteTextureMath.THUMB_LOGICAL_H * PaletteTextureMath.THUMB_SUPERSAMPLE;
        int[] frameBuf = new int[thumbW * thumbH];
        int[] fillBuf = new int[thumbW * thumbH];
        PaletteTextureMath.fillHueThumb(frameBuf, fillBuf);
        registerLinearTexture(textureManager, HUE_THUMB_FRAME_ID, thumbW, thumbH, frameBuf);
        registerLinearTexture(textureManager, HUE_THUMB_FILL_ID, thumbW, thumbH, fillBuf);

        hueState.reset();
        hueState.ensureGenerated(hueScratch);
        hueTexture = registerLinearTexture(textureManager, HUE_ID, PaletteTextureMath.HUE_TEX_WIDTH, PaletteTextureMath.HUE_TEX_HEIGHT, hueScratch);
        hueHandle = new DynamicHandle(HUE_ID, hueTexture.getTextureView(), hueTexture.getSampler(),
                PaletteTextureMath.HUE_TEX_WIDTH, PaletteTextureMath.HUE_TEX_HEIGHT);

        staticInitialized = true;
        staticInitCount++;
        lastStaticInitNanos = System.nanoTime() - startNanos;
        SignPaletteClient.LOGGER.debug("SignPalette static GPU texture cache built in {} ms (init #{}).",
                String.format(java.util.Locale.ROOT, "%.3f", lastStaticInitNanos / 1_000_000.0),
                staticInitCount);
    }

    public boolean isStaticInitialized() {
        return staticInitialized;
    }

    public NineSliceMask getFillMask(int logicalRadius) {
        return fillMasks[PaletteTextureMath.radiusBucketIndex(logicalRadius)];
    }

    public NineSliceMask getBorderMask(int logicalRadius) {
        return borderMasks[PaletteTextureMath.radiusBucketIndex(logicalRadius)];
    }

    public NineSliceMask getShadowMask() {
        return shadowMask;
    }

    public Identifier getHairlineId() {
        return HAIRLINE_ID;
    }

    public Identifier getPickerRingId() {
        return PICKER_RING_ID;
    }

    public Identifier getPickerDotId() {
        return PICKER_DOT_ID;
    }

    public Identifier getHueThumbFrameId() {
        return HUE_THUMB_FRAME_ID;
    }

    public Identifier getHueThumbFillId() {
        return HUE_THUMB_FILL_ID;
    }

    /**
     * Returns the persistent {@code 128×1} Hue rainbow texture handle (uploaded once per client session).
     */
    public DynamicHandle getHueHandle(TextureManager textureManager) {
        ensureStaticInitialized(textureManager);
        return hueHandle;
    }

    /**
     * Returns the persistent {@code 64×64} SV color box texture handle, re-uploading in-place
     * <strong>only</strong> when {@code hue} changes by more than {@link PaletteTextureMath#HUE_DIRTY_EPSILON}.
     * Dragging inside the SV box triggers zero pixel writes, zero allocations, and zero GPU uploads.
     */
    public DynamicHandle getSvHandle(TextureManager textureManager, float hue) {
        ensureStaticInitialized(textureManager);
        if (svTexture == null || isImageClosed(svTexture)) {
            svState.reset();
            svState.updateIfNeeded(hue, svScratch);
            svTexture = registerLinearTexture(
                    textureManager,
                    SV_ID,
                    PaletteTextureMath.SV_TEX_SIZE,
                    PaletteTextureMath.SV_TEX_SIZE,
                    svScratch
            );
            svHandle = new DynamicHandle(SV_ID, svTexture.getTextureView(), svTexture.getSampler(),
                    PaletteTextureMath.SV_TEX_SIZE, PaletteTextureMath.SV_TEX_SIZE);
        } else if (svState.updateIfNeeded(hue, svScratch)) {
            writeBufferToImage(svTexture.getPixels(), PaletteTextureMath.SV_TEX_SIZE, PaletteTextureMath.SV_TEX_SIZE, svScratch);
            svTexture.upload();
        }
        return svHandle;
    }

    /**
     * Returns the persistent {@code 64×1} horizontal gradient preview texture handle, re-uploading in-place
     * <strong>only</strong> when {@code startRgb} or {@code endRgb} actually changes.
     */
    public DynamicHandle getGradientHandle(TextureManager textureManager, int startRgb, int endRgb) {
        ensureStaticInitialized(textureManager);
        if (gradientTexture == null || isImageClosed(gradientTexture)) {
            gradientState.reset();
            gradientState.updateIfNeeded(startRgb, endRgb, gradientScratch);
            gradientTexture = registerLinearTexture(
                    textureManager,
                    GRADIENT_ID,
                    PaletteTextureMath.GRADIENT_TEX_WIDTH,
                    PaletteTextureMath.GRADIENT_TEX_HEIGHT,
                    gradientScratch
            );
            gradientHandle = new DynamicHandle(GRADIENT_ID, gradientTexture.getTextureView(), gradientTexture.getSampler(),
                    PaletteTextureMath.GRADIENT_TEX_WIDTH, PaletteTextureMath.GRADIENT_TEX_HEIGHT);
        } else if (gradientState.updateIfNeeded(startRgb, endRgb, gradientScratch)) {
            writeBufferToImage(gradientTexture.getPixels(), PaletteTextureMath.GRADIENT_TEX_WIDTH, PaletteTextureMath.GRADIENT_TEX_HEIGHT, gradientScratch);
            gradientTexture.upload();
        }
        return gradientHandle;
    }

    /**
     * Releases all cached GPU textures. Call ONLY on client shutdown or explicit full resource teardown —
     * never from {@code AbstractSignEditScreen#removed()}.
     */
    public void releaseAll() {
        if (boundTextureManager != null) {
            for (int i = 0; i < registeredIds.size(); i++) {
                boundTextureManager.release(registeredIds.get(i));
            }
        }
        registeredIds.clear();
        for (int i = 0; i < fillMasks.length; i++) {
            fillMasks[i] = null;
            borderMasks[i] = null;
        }
        shadowMask = null;
        hueTexture = null;
        hueHandle = null;
        svTexture = null;
        svHandle = null;
        gradientTexture = null;
        gradientHandle = null;
        svState.reset();
        hueState.reset();
        gradientState.reset();
        boundTextureManager = null;
        staticInitialized = false;
    }

    public int getStaticInitCount() {
        return staticInitCount;
    }

    public long getLastStaticInitNanos() {
        return lastStaticInitNanos;
    }

    public int getSvUploadCount() {
        return svState.getUpdateCount();
    }

    public int getHueUploadCount() {
        return hueState.getUpdateCount();
    }

    public int getGradientUploadCount() {
        return gradientState.getUpdateCount();
    }

    private boolean isHueTextureAlive() {
        return hueTexture != null && !isImageClosed(hueTexture);
    }

    private static boolean isImageClosed(DynamicTexture texture) {
        NativeImage pixels = texture.getPixels();
        return pixels == null || pixels.isClosed();
    }

    private LinearDynamicTexture registerLinearTexture(
            TextureManager textureManager,
            Identifier id,
            int width,
            int height,
            int[] argbPixels
    ) {
        String label = id.toString();
        LinearDynamicTexture texture = new LinearDynamicTexture(() -> label, width, height);
        writeBufferToImage(texture.getPixels(), width, height, argbPixels);
        texture.upload();
        textureManager.register(id, texture);
        if (!registeredIds.contains(id)) {
            registeredIds.add(id);
        }
        return texture;
    }

    private static void writeBufferToImage(NativeImage image, int width, int height, int[] argbPixels) {
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                image.setPixel(x, y, argbPixels[row + x]);
            }
        }
    }

    /**
     * {@link DynamicTexture} configured with MC 26.3's official RenderPearl {@code CLAMP_TO_EDGE + LINEAR}
     * sampler via {@link RenderSystem#getSamplerCache()} (OpenGL &amp; Vulkan safe, zero raw GL calls).
     */
    private static final class LinearDynamicTexture extends DynamicTexture {
        LinearDynamicTexture(Supplier<String> label, int width, int height) {
            super(label, width, height, false);
            this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
