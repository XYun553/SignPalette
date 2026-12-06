package com.signpalette.ui.render;

import com.signpalette.logic.ColorUtils;

/**
 * Pure Java, zero-Minecraft-dependency procedural pixel math and dirty-state trackers
 * shared between {@link PaletteTextureCache} and headless JUnit 5 tests.
 * <p>
 * Keeps texture footprints minimal:
 * <ul>
 *   <li>9-slice rounded fill &amp; 1px border masks: {@code (2 * r + 3) × (2 * r + 3)} for {@code r ∈ {2, 4, 6, 10}}</li>
 *   <li>Hue rainbow strip: {@code 128 × 1} (generated once per session)</li>
 *   <li>Linear gradient preview strip: {@code 64 × 1} (updated in-place only on color change)</li>
 *   <li>2D SV color box: {@code 64 × 64} (updated in-place only when {@code |Δhue| > 0.001f}, pure integer inner loop)</li>
 * </ul>
 */
public final class PaletteTextureMath {

    /**
     * Discrete pre-baked 9-slice radii shared across all UI controls (never lazily grown during hover/render).
     */
    public static final int[] PREBAKED_RADII = {2, 4, 6, 10};

    /**
     * Width of the flat 9-slice center region inside {@code (2 * r + 3)}.
     * Because {@code corner = r + 1}, the single middle texel at index {@code r + 1} is buffered on both sides
     * by identical flat edge texels at {@code r} and {@code r + 2}, guaranteeing seamless linear filtering.
     */
    public static final int SLICE_CENTER_TEXELS = 1;

    public static final int HUE_TEX_WIDTH = 128;
    public static final int HUE_TEX_HEIGHT = 1;

    public static final int GRADIENT_TEX_WIDTH = 64;
    public static final int GRADIENT_TEX_HEIGHT = 1;

    public static final int SV_TEX_SIZE = 64;
    public static final float HUE_DIRTY_EPSILON = 0.001f;

    public static final int SHADOW_PAD = 4;
    public static final int SHADOW_RADIUS = 8;
    public static final int SHADOW_CORNER = SHADOW_RADIUS + SHADOW_PAD + 1; // 13
    public static final int SHADOW_TEX_SIZE = SHADOW_CORNER * 2 + 3;        // 29

    public static final int HAIRLINE_TEX_WIDTH = 64;
    public static final int HAIRLINE_TEX_HEIGHT = 1;

    public static final int CURSOR_LOGICAL_SIZE = 13;
    public static final int CURSOR_SUPERSAMPLE = 2; // 26x26 with linear filter

    public static final int THUMB_LOGICAL_W = 8;
    public static final int THUMB_LOGICAL_H = 13;
    public static final int THUMB_SUPERSAMPLE = 2; // 16x26 with linear filter

    private PaletteTextureMath() {
    }

    /**
     * Maps any logical corner radius to the index inside {@link #PREBAKED_RADII} ({@code 0..3}).
     */
    public static int radiusBucketIndex(int radius) {
        if (radius <= 3) {
            return 0; // r = 2 (7x7)
        }
        if (radius <= 4) {
            return 1; // r = 4 (11x11)
        }
        if (radius <= 8) {
            return 2; // r = 6 (15x15)
        }
        return 3;     // r = 10 (23x23)
    }

    /**
     * Returns the pre-baked radius corresponding to the requested logical radius.
     */
    public static int snapRadius(int radius) {
        return PREBAKED_RADII[radiusBucketIndex(radius)];
    }

    /**
     * Returns the exact square texture size {@code (2 * r + 3)} for a 9-slice radius {@code r}.
     */
    public static int nineSliceTexSize(int radius) {
        return 2 * Math.max(1, radius) + 3;
    }

    /**
     * Returns the corner width/height {@code (r + 1)} for a 9-slice radius {@code r}.
     */
    public static int nineSliceCorner(int radius) {
        return Math.max(1, radius) + 1;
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
     * Computes the circular angular distance between two normalized hues in {@code [0, 360)}.
     */
    public static float hueDistance(float hueA, float hueB) {
        float diff = Math.abs(ColorUtils.normalizeHue(hueA) - ColorUtils.normalizeHue(hueB));
        return diff > 180.0f ? 360.0f - diff : diff;
    }

    /**
     * Pure-white anti-aliased rounded solid fill 9-slice mask of size {@code (2*r + 3) × (2*r + 3)}.
     */
    public static void fillNineSliceSolid(int[] outArgb, int radius) {
        int size = nineSliceTexSize(radius);
        double half = size * 0.5;
        for (int y = 0; y < size; y++) {
            double py = y + 0.5 - half;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                double px = x + 0.5 - half;
                double dist = roundedRectSdf(px, py, half, half, radius);
                double cov = ColorUtils.clamp(0.5 - dist, 0.0, 1.0);
                int alpha = (int) Math.round(cov * 255.0);
                outArgb[row + x] = (alpha << 24) | 0x00FFFFFF;
            }
        }
    }

    /**
     * Pure-white anti-aliased 1px rounded border 9-slice mask of size {@code (2*r + 3) × (2*r + 3)}.
     */
    public static void fillNineSliceBorder(int[] outArgb, int radius) {
        int size = nineSliceTexSize(radius);
        double half = size * 0.5;
        for (int y = 0; y < size; y++) {
            double py = y + 0.5 - half;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                double px = x + 0.5 - half;
                double dist = roundedRectSdf(px, py, half, half, radius);
                double cov = innerStrokeCoverage(dist, 1.0);
                int alpha = (int) Math.round(cov * 255.0);
                outArgb[row + x] = (alpha << 24) | 0x00FFFFFF;
            }
        }
    }

    /**
     * Pure-white soft Gaussian outer drop-shadow 9-slice mask ({@value #SHADOW_TEX_SIZE}×{@value #SHADOW_TEX_SIZE}).
     * Interior pixels behind the translucent panel remain transparent ({@code alpha = 0}) so glass clarity is unaffected.
     */
    public static void fillPanelShadowMask(int[] outArgb) {
        int size = SHADOW_TEX_SIZE;
        double half = size * 0.5;
        double boxHalf = half - SHADOW_PAD;
        double sigmaSq = 5.2;
        for (int y = 0; y < size; y++) {
            double py = y + 0.5 - half;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                double px = x + 0.5 - half;
                double dist = roundedRectSdf(px, py, boxHalf, boxHalf, SHADOW_RADIUS);
                double alpha = 0.0;
                if (dist > -0.5 && dist < SHADOW_PAD) {
                    double sd = Math.max(0.0, dist);
                    double gauss = Math.exp(-(sd * sd) / sigmaSq);
                    double outerFade = 1.0 - (sd / SHADOW_PAD);
                    double innerKiss = dist < 0.25 ? ColorUtils.clamp((dist + 0.5) / 0.75, 0.0, 1.0) : 1.0;
                    alpha = gauss * outerFade * innerKiss;
                }
                int ai = (int) Math.round(ColorUtils.clamp(alpha, 0.0, 1.0) * 255.0);
                outArgb[row + x] = (ai << 24) | 0x00FFFFFF;
            }
        }
    }

    /**
     * Pure-white horizontal tapered alpha strip ({@code width × 1}) fading smoothly to 0 at both ends.
     * Used for hairline section dividers and overhead specular glass catchlights in a single {@code blit}.
     */
    public static void fillTaperedHairline(int[] outArgb, int width) {
        double denom = Math.max(1.0, width - 1.0);
        for (int x = 0; x < width; x++) {
            double norm = x / denom; // 0..1
            double edgeDist = Math.min(norm, 1.0 - norm); // 0..0.5
            double t = ColorUtils.clamp(edgeDist / 0.28, 0.0, 1.0);
            // Smoothstep curve for graceful fade
            double weight = t * t * (3.0 - 2.0 * t);
            int alpha = (int) Math.round(weight * 255.0);
            outArgb[x] = (alpha << 24) | 0x00FFFFFF;
        }
    }

    /**
     * Fills a {@code 1D} horizontal rainbow Hue strip ({@code width × 1}) using inline HSV math (zero allocations).
     */
    public static void fillHueStrip(int[] outArgb, int width) {
        float invW = width > 1 ? 360.0f / (width - 1) : 0.0f;
        for (int x = 0; x < width; x++) {
            outArgb[x] = 0xFF000000 | pureHueRgb(x * invW);
        }
    }

    /**
     * Fills a {@code 1D} horizontal linear RGB gradient strip ({@code width × 1}) using exact pure-integer interpolation.
     */
    public static void fillGradientStrip(int[] outArgb, int width, int startRgb, int endRgb) {
        int sr = (startRgb >> 16) & 0xFF;
        int sg = (startRgb >> 8) & 0xFF;
        int sb = startRgb & 0xFF;
        if (width <= 1) {
            if (width == 1) {
                outArgb[0] = 0xFF000000 | (sr << 16) | (sg << 8) | sb;
            }
            return;
        }
        int er = (endRgb >> 16) & 0xFF;
        int eg = (endRgb >> 8) & 0xFF;
        int eb = endRgb & 0xFF;
        int maxX = width - 1;
        int half = maxX >> 1;
        int dr = er - sr;
        int dg = eg - sg;
        int db = eb - sb;

        int numR = sr * maxX + half;
        int numG = sg * maxX + half;
        int numB = sb * maxX + half;
        for (int x = 0; x < width; x++) {
            int r = numR / maxX;
            int g = numG / maxX;
            int b = numB / maxX;
            outArgb[x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            numR += dr;
            numG += dg;
            numB += db;
        }
    }

    /**
     * Fills a 2D Saturation (X: 0→1) / Value (Y: 1→0) grid using an exact, branchless pure-integer inner loop
     * (zero {@code Color.HSBtoRGB}, zero object allocations, zero rounding drift).
     */
    public static void fillSvGrid(int[] outArgb, int width, int height, float hue) {
        int pure = pureHueRgb(hue);
        int pr = (pure >> 16) & 0xFF;
        int pg = (pure >> 8) & 0xFF;
        int pb = pure & 0xFF;

        if (width <= 1 || height <= 1) {
            int pixel = 0xFF000000 | pure;
            int total = Math.max(0, width) * Math.max(0, height);
            for (int i = 0; i < total; i++) {
                outArgb[i] = pixel;
            }
            return;
        }

        int maxX = width - 1;
        int maxY = height - 1;
        int denom = maxX * maxY;
        int half = denom >> 1;
        int dr = pr - 255;
        int dg = pg - 255;
        int db = pb - 255;

        for (int y = 0; y < height; y++) {
            int vy = maxY - y;
            int baseNum = vy * 255 * maxX + half;
            int numR = baseNum;
            int numG = baseNum;
            int numB = baseNum;
            int incR = vy * dr;
            int incG = vy * dg;
            int incB = vy * db;
            int row = y * width;

            for (int x = 0; x < width; x++) {
                int r = numR / denom;
                int g = numG / denom;
                int b = numB / denom;
                outArgb[row + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                numR += incR;
                numG += incG;
                numB += incB;
            }
        }
    }

    /**
     * Generates the 2x-supersampled double-ring SV picker cursor and its tintable inner color dot.
     */
    public static void fillPickerCursor(int[] outRingArgb, int[] outDotArgb) {
        int s = CURSOR_SUPERSAMPLE;
        int sizePx = CURSOR_LOGICAL_SIZE * s;
        double center = sizePx * 0.5;
        double aa = 1.0 / s;

        for (int y = 0; y < sizePx; y++) {
            double dy = (y + 0.5 - center) / s;
            int row = y * sizePx;
            for (int x = 0; x < sizePx; x++) {
                double dx = (x + 0.5 - center) / s;
                double r = Math.hypot(dx, dy);

                double dotCov = ColorUtils.clamp((2.45 - r) / aa + 0.5, 0.0, 1.0);
                outDotArgb[row + x] = packArgb(dotCov, 1.0, 1.0, 1.0);

                double outR = 0.0;
                double outG = 0.0;
                double outB = 0.0;
                double outA = 0.0;

                if (r > 4.2 && r < 6.4) {
                    double sd = Math.max(0.0, r - 4.7);
                    outA = Math.exp(-(sd * sd)) * 0.52;
                }
                double innerDark = bandCoverage(r, 2.25, 3.05, aa) * 0.88;
                if (innerDark > 0.0) {
                    outA = innerDark + outA * (1.0 - innerDark);
                }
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
                outRingArgb[row + x] = packArgb(outA, outR, outG, outB);
            }
        }
    }

    /**
     * Generates the 2x-supersampled horizontal hue slider capsule thumb frame and tintable fill.
     */
    public static void fillHueThumb(int[] outFrameArgb, int[] outFillArgb) {
        int s = THUMB_SUPERSAMPLE;
        int wPx = THUMB_LOGICAL_W * s;
        int hPx = THUMB_LOGICAL_H * s;
        double cx = wPx * 0.5;
        double cy = hPx * 0.5;
        double halfW = (THUMB_LOGICAL_W * 0.5 - 1.1) * s;
        double halfH = (THUMB_LOGICAL_H * 0.5 - 1.1) * s;
        double rPx = 2.6 * s;
        double strokePx = Math.max(1.2, 1.15 * s);

        for (int y = 0; y < hPx; y++) {
            double py = y + 0.5 - cy;
            int row = y * wPx;
            for (int x = 0; x < wPx; x++) {
                double px = x + 0.5 - cx;
                double dist = roundedRectSdf(px, py, halfW, halfH, rPx);

                double fillCov = ColorUtils.clamp(0.5 - (dist + strokePx * 0.75), 0.0, 1.0);
                outFillArgb[row + x] = packArgb(fillCov, 1.0, 1.0, 1.0);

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
                outFrameArgb[row + x] = packArgb(outA, outR, outG, outB);
            }
        }
    }

    /**
     * Fast inline conversion of pure hue ({@code S = 1, V = 1}) to 24-bit {@code 0x00RRGGBB}.
     */
    public static int pureHueRgb(float hueDegrees) {
        float h = ColorUtils.normalizeHue(hueDegrees);
        float sector = h / 60.0f;
        int idx = (int) sector;
        float frac = sector - idx;
        int up = Math.round(frac * 255.0f);
        int down = Math.round((1.0f - frac) * 255.0f);
        return switch (idx) {
            case 0 -> (255 << 16) | (up << 8);
            case 1 -> (down << 16) | (255 << 8);
            case 2 -> (255 << 8) | up;
            case 3 -> (down << 8) | 255;
            case 4 -> (up << 16) | 255;
            default -> (255 << 16) | down;
        };
    }

    private static double bandCoverage(double r, double innerR, double outerR, double aa) {
        double lo = ColorUtils.clamp((r - innerR) / aa + 0.5, 0.0, 1.0);
        double hi = ColorUtils.clamp((outerR - r) / aa + 0.5, 0.0, 1.0);
        return Math.min(lo, hi);
    }

    private static int packArgb(double a, double r, double g, double b) {
        int ai = (int) Math.round(ColorUtils.clamp(a, 0.0, 1.0) * 255.0);
        int ri = (int) Math.round(ColorUtils.clamp(r, 0.0, 1.0) * 255.0);
        int gi = (int) Math.round(ColorUtils.clamp(g, 0.0, 1.0) * 255.0);
        int bi = (int) Math.round(ColorUtils.clamp(b, 0.0, 1.0) * 255.0);
        return (ai << 24) | (ri << 16) | (gi << 8) | bi;
    }

    /**
     * Dirty-state tracker for the persistent {@value #SV_TEX_SIZE}×{@value #SV_TEX_SIZE} SV color box texture.
     */
    public static final class SvCacheState {
        private float cachedHue = Float.NaN;
        private int updateCount;

        public boolean shouldUpdate(float hue) {
            float normalized = ColorUtils.normalizeHue(hue);
            return Float.isNaN(cachedHue) || hueDistance(normalized, cachedHue) > HUE_DIRTY_EPSILON;
        }

        public boolean updateIfNeeded(float hue, int[] targetBuffer) {
            float normalized = ColorUtils.normalizeHue(hue);
            if (!Float.isNaN(cachedHue) && hueDistance(normalized, cachedHue) <= HUE_DIRTY_EPSILON) {
                return false;
            }
            fillSvGrid(targetBuffer, SV_TEX_SIZE, SV_TEX_SIZE, normalized);
            cachedHue = normalized;
            updateCount++;
            return true;
        }

        public float getCachedHue() {
            return cachedHue;
        }

        public int getUpdateCount() {
            return updateCount;
        }

        public void reset() {
            cachedHue = Float.NaN;
        }
    }

    /**
     * Dirty-state tracker for the persistent {@value #GRADIENT_TEX_WIDTH}×{@value #GRADIENT_TEX_HEIGHT} gradient bar.
     */
    public static final class GradientCacheState {
        private int cachedStartRgb = -1;
        private int cachedEndRgb = -1;
        private int updateCount;

        public boolean shouldUpdate(int startRgb, int endRgb) {
            return (startRgb & 0x00FFFFFF) != cachedStartRgb || (endRgb & 0x00FFFFFF) != cachedEndRgb;
        }

        public boolean updateIfNeeded(int startRgb, int endRgb, int[] targetBuffer) {
            int sRgb = startRgb & 0x00FFFFFF;
            int eRgb = endRgb & 0x00FFFFFF;
            if (sRgb == cachedStartRgb && eRgb == cachedEndRgb) {
                return false;
            }
            fillGradientStrip(targetBuffer, GRADIENT_TEX_WIDTH, sRgb, eRgb);
            cachedStartRgb = sRgb;
            cachedEndRgb = eRgb;
            updateCount++;
            return true;
        }

        public int getUpdateCount() {
            return updateCount;
        }

        public void reset() {
            cachedStartRgb = -1;
            cachedEndRgb = -1;
        }
    }

    /**
     * One-shot tracker for the persistent {@value #HUE_TEX_WIDTH}×{@value #HUE_TEX_HEIGHT} Hue rainbow bar.
     */
    public static final class HueCacheState {
        private boolean initialized;
        private int updateCount;

        public boolean ensureGenerated(int[] targetBuffer) {
            if (initialized) {
                return false;
            }
            fillHueStrip(targetBuffer, HUE_TEX_WIDTH);
            initialized = true;
            updateCount++;
            return true;
        }

        public boolean isInitialized() {
            return initialized;
        }

        public int getUpdateCount() {
            return updateCount;
        }

        public void reset() {
            initialized = false;
        }
    }
}
