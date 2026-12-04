package com.signpalette.ui;

import java.util.Arrays;

/**
 * Pure responsive layout calculator for the sign edit overlay.
 * Guarantees that side panels never overlap the vanilla sign board or the Done button
 * (always keeping at least {@value #MIN_DONE_CLEARANCE}px above the Done button top edge
 * and at least {@value #MIN_SIGN_GAP}px horizontally away from the sign safe zone).
 */
public final class PaletteLayout {

    public static final int MIN_SIGN_GAP = 16;
    public static final int MIN_DONE_CLEARANCE = 8;
    public static final int MIN_LEFT_WIDTH = 132;
    public static final int IDEAL_LEFT_WIDTH = 156;
    public static final int MIN_RIGHT_WIDTH = 96;
    public static final int IDEAL_RIGHT_WIDTH = 116;
    public static final int STYLE_BUTTON_COUNT = 6;
    public static final int MIN_FIT_HEIGHT = 154;

    private static final int PLAIN_SIGN_HALF_WIDTH = 47;
    private static final int HANGING_SIGN_HALF_WIDTH = 36;
    private static final int PLAIN_SIGN_TOP = 66;
    private static final int HANGING_SIGN_TOP = 76;
    private static final int TITLE_BOTTOM = 49;

    public enum Mode {
        FULL,
        COMPACT,
        AUTO_COLLAPSED
    }

    /**
     * Immutable integer pixel rectangle in GUI coordinate space.
     */
    public record Rect(int x, int y, int width, int height) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public int centerX() {
            return x + width / 2;
        }

        public int centerY() {
            return y + height / 2;
        }

        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }

        public boolean intersects(Rect other) {
            return this.x < other.right()
                    && this.right() > other.x
                    && this.y < other.bottom()
                    && this.bottom() > other.y;
        }
    }

    private final Mode mode;
    private final boolean canFitPanels;
    private final boolean panelsVisible;
    private final boolean compact;
    private final boolean showSectionLabels;
    private final int doneButtonTop;
    private final Rect signSafeZone;

    private final Rect leftPanel;
    private final int leftTitleY;
    private final Rect svBox;
    private final Rect hueSlider;
    private final Rect colorPreview;
    private final Rect hexInput;
    private final Rect insertButton;
    private final int presetLabelY;
    private final Rect presetGrid;
    private final int presetGap;
    private final int recentLabelY;
    private final Rect recentRow;
    private final int recentGap;

    private final Rect rightPanel;
    private final int rightTitleY;
    private final Rect[] styleButtons;
    private final int rightDividerY;
    private final Rect clearLineButton;
    private final Rect collapseButton;

    private final Rect previewBar;
    private final Rect togglePill;

    private PaletteLayout(
            Mode mode,
            boolean canFitPanels,
            boolean panelsVisible,
            boolean compact,
            boolean showSectionLabels,
            int doneButtonTop,
            Rect signSafeZone,
            Rect leftPanel,
            int leftTitleY,
            Rect svBox,
            Rect hueSlider,
            Rect colorPreview,
            Rect hexInput,
            Rect insertButton,
            int presetLabelY,
            Rect presetGrid,
            int presetGap,
            int recentLabelY,
            Rect recentRow,
            int recentGap,
            Rect rightPanel,
            int rightTitleY,
            Rect[] styleButtons,
            int rightDividerY,
            Rect clearLineButton,
            Rect collapseButton,
            Rect previewBar,
            Rect togglePill
    ) {
        this.mode = mode;
        this.canFitPanels = canFitPanels;
        this.panelsVisible = panelsVisible;
        this.compact = compact;
        this.showSectionLabels = showSectionLabels;
        this.doneButtonTop = doneButtonTop;
        this.signSafeZone = signSafeZone;
        this.leftPanel = leftPanel;
        this.leftTitleY = leftTitleY;
        this.svBox = svBox;
        this.hueSlider = hueSlider;
        this.colorPreview = colorPreview;
        this.hexInput = hexInput;
        this.insertButton = insertButton;
        this.presetLabelY = presetLabelY;
        this.presetGrid = presetGrid;
        this.presetGap = presetGap;
        this.recentLabelY = recentLabelY;
        this.recentRow = recentRow;
        this.recentGap = recentGap;
        this.rightPanel = rightPanel;
        this.rightTitleY = rightTitleY;
        this.styleButtons = styleButtons;
        this.rightDividerY = rightDividerY;
        this.clearLineButton = clearLineButton;
        this.collapseButton = collapseButton;
        this.previewBar = previewBar;
        this.togglePill = togglePill;
    }

    /**
     * Computes a responsive layout for the given GUI dimensions and sign type.
     */
    public static PaletteLayout compute(int screenWidth, int screenHeight, boolean hangingSign, boolean userCollapsed) {
        int centerX = screenWidth / 2;
        int doneTop = screenHeight / 4 + 144;
        int maxPanelBottom = Math.min(screenHeight - 6, doneTop - MIN_DONE_CLEARANCE);

        int signHalfW = hangingSign ? HANGING_SIGN_HALF_WIDTH : PLAIN_SIGN_HALF_WIDTH;
        int signTop = hangingSign ? HANGING_SIGN_TOP : PLAIN_SIGN_TOP;
        int signBottom = hangingSign ? 148 : 168;
        int signCenterY = hangingSign ? 112 : 104;
        Rect signSafeZone = new Rect(centerX - signHalfW, signTop, signHalfW * 2, signBottom - signTop);

        int pillW = Math.min(76, Math.max(54, screenWidth - 16));
        int pillH = 18;
        Rect togglePill = new Rect(Math.max(4, screenWidth - pillW - 10), 10, pillW, pillH);

        int minOuterMargin = 4;
        int maxLeftAvail = centerX - signHalfW - MIN_SIGN_GAP - minOuterMargin;
        int maxRightAvail = screenWidth - (centerX + signHalfW + MIN_SIGN_GAP) - minOuterMargin;
        int minTopMargin = 6;
        int maxAvailHeight = maxPanelBottom - minTopMargin;

        boolean canFit = maxLeftAvail >= MIN_LEFT_WIDTH
                && maxRightAvail >= MIN_RIGHT_WIDTH
                && maxAvailHeight >= MIN_FIT_HEIGHT;

        if (!canFit) {
            Rect preview = computePreviewBar(screenWidth, hangingSign, null, null);
            return new PaletteLayout(
                    Mode.AUTO_COLLAPSED,
                    false,
                    false,
                    true,
                    false,
                    doneTop,
                    signSafeZone,
                    new Rect(0, 0, 0, 0),
                    0,
                    new Rect(0, 0, 0, 0),
                    new Rect(0, 0, 0, 0),
                    new Rect(0, 0, 0, 0),
                    new Rect(0, 0, 0, 0),
                    new Rect(0, 0, 0, 0),
                    0,
                    new Rect(0, 0, 0, 0),
                    2,
                    0,
                    new Rect(0, 0, 0, 0),
                    2,
                    new Rect(0, 0, 0, 0),
                    0,
                    emptyStyleButtons(),
                    0,
                    new Rect(0, 0, 0, 0),
                    new Rect(0, 0, 0, 0),
                    preview,
                    togglePill
            );
        }

        boolean compact = maxLeftAvail < IDEAL_LEFT_WIDTH + 6
                || maxRightAvail < IDEAL_RIGHT_WIDTH + 6
                || maxAvailHeight < 208;
        Mode mode = compact ? Mode.COMPACT : Mode.FULL;
        boolean showLabels = maxAvailHeight >= 232 && !compact;

        int outerMargin = compact ? 6 : 10;
        int leftSpace = centerX - signHalfW - MIN_SIGN_GAP - outerMargin;
        int rightSpace = screenWidth - (centerX + signHalfW + MIN_SIGN_GAP) - outerMargin;
        if (leftSpace < MIN_LEFT_WIDTH || rightSpace < MIN_RIGHT_WIDTH) {
            outerMargin = minOuterMargin;
            leftSpace = maxLeftAvail;
            rightSpace = maxRightAvail;
        }

        int leftW = clampInt(leftSpace, MIN_LEFT_WIDTH, IDEAL_LEFT_WIDTH);
        int rightW = clampInt(rightSpace, MIN_RIGHT_WIDTH, IDEAL_RIGHT_WIDTH);

        int extraLeft = leftSpace - leftW;
        int extraRight = rightSpace - rightW;
        int extraSymmetric = Math.min(extraLeft, extraRight);
        int signGap = MIN_SIGN_GAP + Math.min(24, extraSymmetric / 5);

        int leftX = centerX - signHalfW - signGap - leftW;
        int rightX = centerX + signHalfW + signGap;
        if (leftX < outerMargin) {
            leftX = outerMargin;
        }
        if (rightX + rightW > screenWidth - outerMargin) {
            rightX = screenWidth - outerMargin - rightW;
        }

        int topMargin = compact ? 6 : 10;
        int availH = Math.max(MIN_FIT_HEIGHT, maxPanelBottom - topMargin);

        // Compute left panel vertical metrics
        int lPad = compact ? 7 : (showLabels ? 10 : 8);
        int lGap = compact ? 4 : (showLabels ? 6 : 5);
        int titleH = 9;
        int hueH = compact ? 8 : 10;
        int hexRowH = compact ? 15 : 18;
        int presetGap = compact ? 2 : (showLabels ? 4 : 3);
        int presetCellH = compact ? 9 : (showLabels ? 13 : 11);
        int presetGridH = presetCellH * 4 + presetGap * 3;
        int recentGap = compact ? 2 : 3;
        int recentH = compact ? 9 : 12;
        int labelsOverhead = showLabels ? (8 + 3) * 2 : 0;

        int fixedLeftH = lPad * 2
                + titleH + lGap
                + lGap // after SV
                + hueH + lGap
                + hexRowH + lGap
                + labelsOverhead
                + presetGridH + lGap
                + recentH;

        int maxSvH = showLabels ? 82 : (compact ? 58 : 72);
        int minSvH = 34;
        int svH = clampInt(availH - fixedLeftH, minSvH, maxSvH);
        int leftH = fixedLeftH + svH;

        // Guarantee strict top/bottom compliance even on edge heights
        if (leftH > availH) {
            int overflow = leftH - availH;
            int reduceSv = Math.min(overflow, Math.max(0, svH - 28));
            svH -= reduceSv;
            leftH -= reduceSv;
        }

        // Compute right panel vertical metrics
        int rPad = compact ? 7 : (showLabels ? 10 : 8);
        int rGap = compact ? 2 : (showLabels ? 4 : 3);
        int dividerSpace = compact ? 5 : 7;
        int rFixed = rPad * 2 + titleH + (compact ? 4 : 6) + dividerSpace + rGap * (STYLE_BUTTON_COUNT - 1) + rGap;
        int btnH = clampInt((Math.min(availH, leftH) - rFixed) / (STYLE_BUTTON_COUNT + 2), 13, 20);
        int rightH = rFixed + btnH * (STYLE_BUTTON_COUNT + 2);

        // Vertically align around signCenterY, clamped strictly above doneTop - 8
        int leftY = placeVertically(signCenterY, leftH, topMargin, maxPanelBottom);
        int rightY = placeVertically(leftY + leftH / 2, rightH, topMargin, maxPanelBottom);

        Rect leftPanel = new Rect(leftX, leftY, leftW, leftH);
        int lInnerX = leftX + lPad;
        int lInnerW = leftW - lPad * 2;
        int ly = leftY + lPad;

        int leftTitleY = ly;
        ly += titleH + lGap;

        Rect svBox = new Rect(lInnerX, ly, lInnerW, svH);
        ly += svH + lGap;

        Rect hueSlider = new Rect(lInnerX, ly, lInnerW, hueH);
        ly += hueH + lGap;

        int previewW = hexRowH;
        int insertW = compact ? 28 : 34;
        int rowGap = compact ? 3 : 4;
        int hexW = Math.max(44, lInnerW - previewW - insertW - rowGap * 2);
        Rect colorPreview = new Rect(lInnerX, ly, previewW, hexRowH);
        Rect hexInput = new Rect(colorPreview.right() + rowGap, ly, hexW, hexRowH);
        Rect insertButton = new Rect(hexInput.right() + rowGap, ly, lInnerX + lInnerW - (hexInput.right() + rowGap), hexRowH);
        ly += hexRowH + lGap;

        int presetLabelY = ly;
        if (showLabels) {
            ly += 8 + 3;
        }
        Rect presetGrid = new Rect(lInnerX, ly, lInnerW, presetGridH);
        ly += presetGridH + lGap;

        int recentLabelY = ly;
        if (showLabels) {
            ly += 8 + 3;
        }
        Rect recentRow = new Rect(lInnerX, ly, lInnerW, recentH);

        Rect rightPanel = new Rect(rightX, rightY, rightW, rightH);
        int rInnerX = rightX + rPad;
        int rInnerW = rightW - rPad * 2;
        int ry = rightY + rPad;

        int rightTitleY = ry;
        ry += titleH + (compact ? 4 : 6);

        Rect[] styleButtons = new Rect[STYLE_BUTTON_COUNT];
        for (int i = 0; i < STYLE_BUTTON_COUNT; i++) {
            styleButtons[i] = new Rect(rInnerX, ry, rInnerW, btnH);
            ry += btnH + (i < STYLE_BUTTON_COUNT - 1 ? rGap : 0);
        }

        int rightDividerY = ry + dividerSpace / 2;
        ry += dividerSpace;

        Rect clearLineButton = new Rect(rInnerX, ry, rInnerW, btnH);
        ry += btnH + rGap;
        Rect collapseButton = new Rect(rInnerX, ry, rInnerW, btnH);

        boolean panelsVisible = !userCollapsed;
        Rect previewBar = computePreviewBar(
                screenWidth,
                hangingSign,
                panelsVisible ? leftPanel : null,
                panelsVisible ? rightPanel : null
        );

        return new PaletteLayout(
                mode,
                true,
                panelsVisible,
                compact,
                showLabels,
                doneTop,
                signSafeZone,
                leftPanel,
                leftTitleY,
                svBox,
                hueSlider,
                colorPreview,
                hexInput,
                insertButton,
                presetLabelY,
                presetGrid,
                presetGap,
                recentLabelY,
                recentRow,
                recentGap,
                rightPanel,
                rightTitleY,
                styleButtons,
                rightDividerY,
                clearLineButton,
                collapseButton,
                previewBar,
                togglePill
        );
    }

    private static Rect computePreviewBar(int screenWidth, boolean hangingSign, Rect leftPanel, Rect rightPanel) {
        int y = hangingSign ? 53 : 50;
        int h = hangingSign ? 18 : 15;
        int maxTop = (hangingSign ? HANGING_SIGN_TOP : PLAIN_SIGN_TOP) - 1;
        if (y + h > maxTop) {
            h = Math.max(12, maxTop - y);
        }
        if (y < TITLE_BOTTOM + 1) {
            y = TITLE_BOTTOM + 1;
        }

        int maxWidth = Math.min(200, Math.max(84, screenWidth - 20));
        if (leftPanel != null && rightPanel != null) {
            boolean overlapsVertically = (y < leftPanel.bottom() && y + h > leftPanel.y())
                    || (y < rightPanel.bottom() && y + h > rightPanel.y());
            if (overlapsVertically) {
                int gapBetween = rightPanel.x() - leftPanel.right() - 12;
                maxWidth = Math.min(maxWidth, Math.max(76, gapBetween));
            }
        }
        int x = (screenWidth - maxWidth) / 2;
        return new Rect(x, y, maxWidth, h);
    }

    private static int placeVertically(int targetCenterY, int height, int minTop, int maxBottom) {
        int y = targetCenterY - height / 2;
        if (y + height > maxBottom) {
            y = maxBottom - height;
        }
        if (y < minTop) {
            y = minTop;
        }
        return y;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static Rect[] emptyStyleButtons() {
        Rect[] arr = new Rect[STYLE_BUTTON_COUNT];
        Arrays.fill(arr, new Rect(0, 0, 0, 0));
        return arr;
    }

    public Mode mode() {
        return mode;
    }

    public boolean canFitPanels() {
        return canFitPanels;
    }

    public boolean panelsVisible() {
        return panelsVisible;
    }

    public boolean isCompact() {
        return compact;
    }

    public boolean showSectionLabels() {
        return showSectionLabels;
    }

    public int doneButtonTop() {
        return doneButtonTop;
    }

    public Rect signSafeZone() {
        return signSafeZone;
    }

    public Rect leftPanel() {
        return leftPanel;
    }

    public int leftTitleY() {
        return leftTitleY;
    }

    public Rect svBox() {
        return svBox;
    }

    public Rect hueSlider() {
        return hueSlider;
    }

    public Rect colorPreview() {
        return colorPreview;
    }

    public Rect hexInput() {
        return hexInput;
    }

    public Rect insertButton() {
        return insertButton;
    }

    public int presetLabelY() {
        return presetLabelY;
    }

    public Rect presetGrid() {
        return presetGrid;
    }

    public int presetGap() {
        return presetGap;
    }

    public int recentLabelY() {
        return recentLabelY;
    }

    public Rect recentRow() {
        return recentRow;
    }

    public int recentGap() {
        return recentGap;
    }

    public Rect rightPanel() {
        return rightPanel;
    }

    public int rightTitleY() {
        return rightTitleY;
    }

    public Rect[] styleButtons() {
        return styleButtons;
    }

    public int rightDividerY() {
        return rightDividerY;
    }

    public Rect clearLineButton() {
        return clearLineButton;
    }

    public Rect collapseButton() {
        return collapseButton;
    }

    public Rect previewBar() {
        return previewBar;
    }

    public Rect togglePill() {
        return togglePill;
    }
}
