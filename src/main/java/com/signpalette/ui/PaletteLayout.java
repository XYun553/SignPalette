package com.signpalette.ui;

import java.util.Arrays;

/**
 * Pure responsive layout calculator for the sign edit overlay.
 * <p>
 * Hard geometric guarantees whenever side panels are visible:
 * <ul>
 *   <li>Central button exclusion zone {@code [centerX - 100, centerX + 100]} is protected with at least
 *       {@value #MIN_CENTER_GAP}px clearance on each side:
 *       {@code leftPanel.right() <= centerX - 116} and {@code rightPanel.x() >= centerX + 116}.</li>
 *   <li>Top of both panels stays at or below {@value #TOP_SAFE_MARGIN}px to clear top-left HUD overlays.</li>
 *   <li>Bottom of both panels prefers staying at least {@value #MIN_DONE_CLEARANCE}px above the Done button top;
 *       even if a tiny screen requires slight downward extension, horizontal separation guarantees zero overlap.</li>
 *   <li>Top live preview bar stays {@code <= 196px} wide, at least {@value #MIN_PREVIEW_SIDE_GAP}px away from
 *       each side panel, below the lifted title ({@value #TITLE_Y_WITH_PREVIEW}..{@value #TITLE_BOTTOM_WITH_PREVIEW}),
 *       and at least {@value #MIN_PREVIEW_SIGN_GAP}px above the sign wood board top edge.</li>
 * </ul>
 */
public final class PaletteLayout {

    public static final int CENTER_BUTTON_HALF_WIDTH = 100;
    public static final int MIN_CENTER_GAP = 16;
    public static final int CENTER_SAFE_HALF_WIDTH = CENTER_BUTTON_HALF_WIDTH + MIN_CENTER_GAP; // 116px
    public static final int MIN_DONE_CLEARANCE = 8;
    public static final int TOP_SAFE_MARGIN = 22;
    public static final int BOTTOM_SCREEN_MARGIN = 8;

    public static final int MIN_PREVIEW_SIDE_GAP = 10;
    public static final int MAX_PREVIEW_WIDTH = 196;
    public static final int MIN_PREVIEW_SIGN_GAP = 6;

    public static final int TITLE_Y_WITH_PREVIEW = 22;
    public static final int TITLE_HEIGHT = 9;
    public static final int TITLE_BOTTOM_WITH_PREVIEW = TITLE_Y_WITH_PREVIEW + TITLE_HEIGHT; // 31

    public static final int MIN_LEFT_WIDTH = 114;
    public static final int IDEAL_LEFT_WIDTH = 166;
    public static final int MIN_RIGHT_WIDTH = 104;
    public static final int IDEAL_RIGHT_WIDTH = 138;
    public static final int STYLE_BUTTON_COUNT = 6;
    public static final int MIN_FIT_HEIGHT = 152;

    private static final int PLAIN_SIGN_HALF_WIDTH = 47;
    private static final int HANGING_SIGN_HALF_WIDTH = 36;
    private static final int PLAIN_SIGN_TOP = 66;
    private static final int HANGING_SIGN_TOP = 76;

    public enum Mode {
        FULL,
        COMPACT,
        AUTO_COLLAPSED
    }

    /**
     * Immutable integer pixel rectangle in GUI coordinate space.
     */
    public record Rect(int x, int y, int width, int height) {
        public static final Rect EMPTY = new Rect(0, 0, 0, 0);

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

        public boolean isEmpty() {
            return width <= 0 || height <= 0;
        }

        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }

        public boolean intersects(Rect other) {
            if (this.isEmpty() || other.isEmpty()) {
                return false;
            }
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
    private final boolean gradientMode;
    private final boolean showSectionLabels;
    private final boolean showRecentRow;
    private final int doneButtonTop;
    private final Rect centerButtonZone;
    private final Rect signSafeZone;

    // Left panel
    private final Rect leftPanel;
    private final int leftTitleX;
    private final int leftTitleY;
    private final Rect modeSwitch;
    private final Rect solidTab;
    private final Rect gradientTab;
    private final Rect svBox;
    private final Rect hueSlider;
    private final Rect gradStartSlot;
    private final Rect gradSwapButton;
    private final Rect gradEndSlot;
    private final int gradEditingLabelY;
    private final Rect gradPreviewBar;
    private final Rect colorPreview;
    private final Rect hexInput;
    private final Rect insertButton;
    private final int presetLabelY;
    private final Rect presetGrid;
    private final int presetGap;
    private final int recentLabelY;
    private final Rect recentRow;
    private final int recentGap;

    // Right panel (3 grouped sections, 2-column grid)
    private final Rect rightPanel;
    private final int styleHeaderY;
    private final Rect[] styleButtons;
    private final int divider1Y;
    private final int copyHeaderY;
    private final Rect copyLineButton;
    private final Rect copyAllButton;
    private final int divider2Y;
    private final int actionHeaderY;
    private final Rect clearLineButton;
    private final Rect collapseButton;

    // Floating center elements
    private final Rect previewBar;
    private final Rect togglePill;
    private final int toastCenterX;
    private final int toastBottomY;

    private PaletteLayout(
            Mode mode,
            boolean canFitPanels,
            boolean panelsVisible,
            boolean compact,
            boolean gradientMode,
            boolean showSectionLabels,
            boolean showRecentRow,
            int doneButtonTop,
            Rect centerButtonZone,
            Rect signSafeZone,
            Rect leftPanel,
            int leftTitleX,
            int leftTitleY,
            Rect modeSwitch,
            Rect solidTab,
            Rect gradientTab,
            Rect svBox,
            Rect hueSlider,
            Rect gradStartSlot,
            Rect gradSwapButton,
            Rect gradEndSlot,
            int gradEditingLabelY,
            Rect gradPreviewBar,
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
            int styleHeaderY,
            Rect[] styleButtons,
            int divider1Y,
            int copyHeaderY,
            Rect copyLineButton,
            Rect copyAllButton,
            int divider2Y,
            int actionHeaderY,
            Rect clearLineButton,
            Rect collapseButton,
            Rect previewBar,
            Rect togglePill,
            int toastCenterX,
            int toastBottomY
    ) {
        this.mode = mode;
        this.canFitPanels = canFitPanels;
        this.panelsVisible = panelsVisible;
        this.compact = compact;
        this.gradientMode = gradientMode;
        this.showSectionLabels = showSectionLabels;
        this.showRecentRow = showRecentRow;
        this.doneButtonTop = doneButtonTop;
        this.centerButtonZone = centerButtonZone;
        this.signSafeZone = signSafeZone;
        this.leftPanel = leftPanel;
        this.leftTitleX = leftTitleX;
        this.leftTitleY = leftTitleY;
        this.modeSwitch = modeSwitch;
        this.solidTab = solidTab;
        this.gradientTab = gradientTab;
        this.svBox = svBox;
        this.hueSlider = hueSlider;
        this.gradStartSlot = gradStartSlot;
        this.gradSwapButton = gradSwapButton;
        this.gradEndSlot = gradEndSlot;
        this.gradEditingLabelY = gradEditingLabelY;
        this.gradPreviewBar = gradPreviewBar;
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
        this.styleHeaderY = styleHeaderY;
        this.styleButtons = styleButtons;
        this.divider1Y = divider1Y;
        this.copyHeaderY = copyHeaderY;
        this.copyLineButton = copyLineButton;
        this.copyAllButton = copyAllButton;
        this.divider2Y = divider2Y;
        this.actionHeaderY = actionHeaderY;
        this.clearLineButton = clearLineButton;
        this.collapseButton = collapseButton;
        this.previewBar = previewBar;
        this.togglePill = togglePill;
        this.toastCenterX = toastCenterX;
        this.toastBottomY = toastBottomY;
    }

    /**
     * Convenience overload defaulting to solid color mode.
     */
    public static PaletteLayout compute(int screenWidth, int screenHeight, boolean hangingSign, boolean userCollapsed) {
        return compute(screenWidth, screenHeight, hangingSign, userCollapsed, false);
    }

    /**
     * Computes a responsive, non-overlapping layout for the given GUI dimensions, sign type, and picker mode.
     */
    public static PaletteLayout compute(
            int screenWidth,
            int screenHeight,
            boolean hangingSign,
            boolean userCollapsed,
            boolean gradientMode
    ) {
        int centerX = screenWidth / 2;
        int doneTop = screenHeight / 4 + 144;
        Rect centerButtonZone = new Rect(centerX - CENTER_BUTTON_HALF_WIDTH, doneTop, CENTER_BUTTON_HALF_WIDTH * 2, 20);

        int signHalfW = hangingSign ? HANGING_SIGN_HALF_WIDTH : PLAIN_SIGN_HALF_WIDTH;
        int signTop = hangingSign ? HANGING_SIGN_TOP : PLAIN_SIGN_TOP;
        int signBottom = hangingSign ? 148 : 168;
        Rect signSafeZone = new Rect(centerX - signHalfW, signTop, signHalfW * 2, signBottom - signTop);

        int pillW = Math.min(78, Math.max(54, screenWidth - 16));
        int pillH = 18;
        Rect togglePill = new Rect(Math.max(4, screenWidth - pillW - 10), 10, pillW, pillH);

        int toastBottomY = Math.max(signBottom + 20, Math.min(screenHeight - 8, doneTop - 8));
        if (toastBottomY > doneTop - 6 && doneTop > 40) {
            toastBottomY = doneTop - 6;
        }

        // Strict horizontal exclusion around [centerX - 100, centerX + 100] + 16px gap on each side
        int leftHardRight = centerX - CENTER_SAFE_HALF_WIDTH;
        int rightHardLeft = centerX + CENTER_SAFE_HALF_WIDTH;

        int minOuterMargin = 4;
        int maxLeftAvail = leftHardRight - minOuterMargin;
        int maxRightAvail = (screenWidth - minOuterMargin) - rightHardLeft;

        int topMargin = TOP_SAFE_MARGIN;
        int hardMaxBottom = screenHeight - BOTTOM_SCREEN_MARGIN;
        int preferredMaxBottom = Math.min(hardMaxBottom, doneTop - MIN_DONE_CLEARANCE);
        int hardAvailH = hardMaxBottom - topMargin;
        int preferredAvailH = preferredMaxBottom - topMargin;

        boolean canFit = maxLeftAvail >= MIN_LEFT_WIDTH
                && maxRightAvail >= MIN_RIGHT_WIDTH
                && hardAvailH >= MIN_FIT_HEIGHT;

        if (!canFit) {
            Rect preview = computePreviewBar(screenWidth, hangingSign, null, null);
            return new PaletteLayout(
                    Mode.AUTO_COLLAPSED,
                    false,
                    false,
                    true,
                    gradientMode,
                    false,
                    false,
                    doneTop,
                    centerButtonZone,
                    signSafeZone,
                    Rect.EMPTY, 0, 0, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY,
                    Rect.EMPTY, Rect.EMPTY,
                    Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, -1, Rect.EMPTY,
                    Rect.EMPTY, Rect.EMPTY, Rect.EMPTY,
                    0, Rect.EMPTY, 2,
                    0, Rect.EMPTY, 2,
                    Rect.EMPTY, 0, emptyStyleButtons(),
                    0, 0, Rect.EMPTY, Rect.EMPTY,
                    0, 0, Rect.EMPTY, Rect.EMPTY,
                    preview,
                    togglePill,
                    centerX,
                    toastBottomY
            );
        }

        boolean compact = maxLeftAvail < IDEAL_LEFT_WIDTH + 6
                || maxRightAvail < IDEAL_RIGHT_WIDTH + 6
                || preferredAvailH < 200;
        Mode mode = compact ? Mode.COMPACT : Mode.FULL;

        // Choose outer margin gracefully while never violating the center exclusion zone
        int outerMargin = compact ? 5 : 12;
        if (leftHardRight - outerMargin < MIN_LEFT_WIDTH || (screenWidth - outerMargin) - rightHardLeft < MIN_RIGHT_WIDTH) {
            outerMargin = minOuterMargin;
        }
        int leftSpace = leftHardRight - outerMargin;
        int rightSpace = (screenWidth - outerMargin) - rightHardLeft;

        int leftW = clampInt(leftSpace, MIN_LEFT_WIDTH, IDEAL_LEFT_WIDTH);
        int rightW = clampInt(rightSpace, MIN_RIGHT_WIDTH, IDEAL_RIGHT_WIDTH);

        // Give slightly wider breathing room around center on large displays (still strictly outside ±116)
        int extraSymmetric = Math.min(leftSpace - leftW, rightSpace - rightW);
        int extraGap = Math.min(22, extraSymmetric / 6);
        int leftX = leftHardRight - extraGap - leftW;
        int rightX = rightHardLeft + extraGap;
        if (leftX < outerMargin) {
            leftX = outerMargin;
        }
        if (rightX + rightW > screenWidth - outerMargin) {
            rightX = screenWidth - outerMargin - rightW;
        }
        // Final clamp guaranteeing hard center exclusion contract
        if (leftX + leftW > leftHardRight) {
            leftW = Math.max(MIN_LEFT_WIDTH, leftHardRight - leftX);
        }
        if (rightX < rightHardLeft) {
            rightX = rightHardLeft;
        }

        // Target preferred height above Done button; allow slight safe downward extension on tiny heights
        int targetBudgetH = preferredAvailH >= MIN_FIT_HEIGHT ? preferredAvailH : hardAvailH;
        boolean tightWidth = leftW < 134;
        boolean showLabels = !compact && targetBudgetH >= 232 && (!gradientMode || targetBudgetH >= 274);

        // --- Left panel vertical layout ---
        int lPad = tightWidth ? 5 : (compact ? 6 : (showLabels ? 9 : 8));
        int lGap = compact ? 3 : (showLabels ? 5 : 4);
        int headerH = compact ? 13 : 15;
        int hueH = compact ? 8 : 9;
        int hexRowH = compact ? 15 : 17;
        int presetGap = compact ? 2 : (showLabels ? 3 : 2);
        int recentGap = compact ? 2 : 3;

        int presetCellH;
        int recentH;
        boolean showRecent;
        int gradSlotH = 0;
        int gradHintH = 0;
        int gradBarH = 0;
        int gradExtraH = 0;

        if (gradientMode) {
            presetCellH = compact ? 9 : (targetBudgetH >= 232 ? 11 : 10);
            showRecent = targetBudgetH >= 236;
            recentH = showRecent ? 10 : 0;
            gradSlotH = compact ? 15 : 17;
            gradHintH = targetBudgetH >= 194 ? 9 : 0;
            gradBarH = compact ? 7 : 9;
            gradExtraH = gradSlotH
                    + (gradHintH > 0 ? 2 + gradHintH + lGap : lGap)
                    + gradBarH + lGap;
        } else {
            presetCellH = compact ? 9 : (showLabels ? 13 : 11);
            showRecent = true;
            recentH = compact ? 9 : 11;
        }

        int presetGridH = presetCellH * 4 + presetGap * 3;
        int presetLabelOverhead = showLabels ? (8 + 2) : 0;
        int recentLabelOverhead = (showLabels && showRecent) ? (8 + 2) : 0;
        int recentBlockH = showRecent ? (lGap + recentLabelOverhead + recentH) : 0;

        int fixedLeftH = lPad * 2
                + headerH + lGap
                + lGap // below SV
                + hueH + lGap
                + gradExtraH
                + hexRowH + lGap
                + presetLabelOverhead
                + presetGridH
                + recentBlockH;

        int maxSvH = gradientMode
                ? (targetBudgetH >= 236 ? 66 : (compact ? 42 : 52))
                : (showLabels ? 82 : (compact ? 52 : 66));
        int minSvH = 34;
        int svH = clampInt(targetBudgetH - fixedLeftH, minSvH, maxSvH);
        int leftH = fixedLeftH + svH;

        // If preferred height was slightly exceeded, try keeping within hard screen bounds gracefully
        if (leftH > hardAvailH) {
            int reduce = Math.min(leftH - hardAvailH, Math.max(0, svH - 26));
            svH -= reduce;
            leftH -= reduce;
        }

        // --- Right panel vertical layout (3 sections, 2-column grid) ---
        int rPad = rightW < 118 ? 6 : (compact ? 7 : 9);
        int rColGap = rightW < 118 ? 3 : 4;
        int rRowGap = compact ? 2 : (targetBudgetH >= 225 ? 4 : 3);
        int secHeaderH = 9;
        int secHeaderGap = compact ? 2 : 4;
        int dividerSpace = compact ? 7 : 10;

        int rFixed = rPad * 2
                + secHeaderH * 3
                + secHeaderGap * 3
                + rRowGap * 2 // 3 style rows -> 2 gaps
                + dividerSpace * 2;
        int idealBtnH = compact ? 16 : (targetBudgetH >= 228 ? 21 : 18);
        int maxBtnByBudget = Math.max(13, (Math.min(targetBudgetH, leftH + 8) - rFixed) / 5);
        int btnH = clampInt(Math.min(idealBtnH, maxBtnByBudget), 13, 21);
        int rightH = rFixed + btnH * 5;

        // Vertical placement: prefer upper-middle inside [topMargin, preferredMaxBottom],
        // never violating topMargin unless screen itself is impossibly short.
        int effectiveLeftBottom = leftH <= preferredAvailH ? preferredMaxBottom : hardMaxBottom;
        int effectiveRightBottom = rightH <= preferredAvailH ? preferredMaxBottom : hardMaxBottom;
        int targetCenterY = topMargin + Math.max(leftH, rightH) / 2;
        if (preferredAvailH > leftH) {
            // Gently float panels toward visual center of the editing zone (biased slightly upper-middle)
            int editingCenterY = (topMargin + preferredMaxBottom) / 2 - 4;
            targetCenterY = Math.max(topMargin + leftH / 2, editingCenterY);
        }

        int leftY = placeVertically(targetCenterY, leftH, topMargin, effectiveLeftBottom);
        int rightY = placeVertically(leftY + leftH / 2, rightH, topMargin, effectiveRightBottom);

        // --- Populate Left Panel child rects ---
        Rect leftPanel = new Rect(leftX, leftY, leftW, leftH);
        int lInnerX = leftX + lPad;
        int lInnerW = leftW - lPad * 2;
        int ly = leftY + lPad;

        int switchW = tightWidth ? 50 : 60;
        int switchH = headerH;
        Rect modeSwitch = new Rect(lInnerX + lInnerW - switchW, ly, switchW, switchH);
        int halfSwitch = switchW / 2;
        Rect solidTab = new Rect(modeSwitch.x(), modeSwitch.y(), halfSwitch, switchH);
        Rect gradientTab = new Rect(modeSwitch.x() + halfSwitch, modeSwitch.y(), switchW - halfSwitch, switchH);
        int leftTitleX = lInnerX + 1;
        int leftTitleY = ly + (headerH - TITLE_HEIGHT) / 2 + 1;
        ly += headerH + lGap;

        Rect svBox = new Rect(lInnerX, ly, lInnerW, svH);
        ly += svH + lGap;

        Rect hueSlider = new Rect(lInnerX, ly, lInnerW, hueH);
        ly += hueH + lGap;

        Rect gradStartSlot = Rect.EMPTY;
        Rect gradSwapButton = Rect.EMPTY;
        Rect gradEndSlot = Rect.EMPTY;
        int gradEditingLabelY = -1;
        Rect gradPreviewBar = Rect.EMPTY;

        if (gradientMode) {
            int swapW = tightWidth ? 13 : 16;
            int slotGap = tightWidth ? 2 : 3;
            int slotW = Math.max(30, (lInnerW - swapW - slotGap * 2) / 2);
            gradStartSlot = new Rect(lInnerX, ly, slotW, gradSlotH);
            gradSwapButton = new Rect(gradStartSlot.right() + slotGap, ly, swapW, gradSlotH);
            int endX = gradSwapButton.right() + slotGap;
            gradEndSlot = new Rect(endX, ly, Math.max(30, lInnerX + lInnerW - endX), gradSlotH);
            ly += gradSlotH + (gradHintH > 0 ? 2 : lGap);

            if (gradHintH > 0) {
                gradEditingLabelY = ly;
                ly += gradHintH + lGap;
            }
            gradPreviewBar = new Rect(lInnerX, ly, lInnerW, gradBarH);
            ly += gradBarH + lGap;
        }

        int rowGap = tightWidth ? 2 : 3;
        int previewW = (gradientMode && tightWidth) ? 0 : hexRowH;
        int insertW;
        if (gradientMode) {
            insertW = tightWidth ? 44 : 52;
        } else {
            insertW = tightWidth ? 28 : 34;
        }
        Rect colorPreview = previewW > 0 ? new Rect(lInnerX, ly, previewW, hexRowH) : Rect.EMPTY;
        int hexX = previewW > 0 ? colorPreview.right() + rowGap : lInnerX;
        int hexW = Math.max(46, lInnerX + lInnerW - hexX - insertW - rowGap);
        Rect hexInput = new Rect(hexX, ly, hexW, hexRowH);
        int insX = hexInput.right() + rowGap;
        Rect insertButton = new Rect(insX, ly, Math.max(24, lInnerX + lInnerW - insX), hexRowH);
        ly += hexRowH + lGap;

        int presetLabelY = ly;
        if (showLabels) {
            ly += 8 + 2;
        }
        Rect presetGrid = new Rect(lInnerX, ly, lInnerW, presetGridH);
        ly += presetGridH;

        int recentLabelY = ly;
        Rect recentRow = Rect.EMPTY;
        if (showRecent) {
            ly += lGap;
            recentLabelY = ly;
            if (showLabels) {
                ly += 8 + 2;
            }
            recentRow = new Rect(lInnerX, ly, lInnerW, recentH);
        }

        // --- Populate Right Panel child rects (3 grouped sections, 2-column grid) ---
        Rect rightPanel = new Rect(rightX, rightY, rightW, rightH);
        int rInnerX = rightX + rPad;
        int rInnerW = rightW - rPad * 2;
        int colW = (rInnerW - rColGap) / 2;
        int col2X = rInnerX + colW + rColGap;
        int col2W = rInnerW - colW - rColGap;
        int ry = rightY + rPad;

        // Section 1: 文本样式 (2x2 + 1x2)
        int styleHeaderY = ry;
        ry += secHeaderH + secHeaderGap;

        Rect[] styleButtons = new Rect[STYLE_BUTTON_COUNT];
        for (int row = 0; row < 3; row++) {
            styleButtons[row * 2] = new Rect(rInnerX, ry, colW, btnH);
            styleButtons[row * 2 + 1] = new Rect(col2X, ry, col2W, btnH);
            ry += btnH + (row < 2 ? rRowGap : 0);
        }

        int divider1Y = ry + dividerSpace / 2;
        ry += dividerSpace;

        // Section 2: 内容复制 (1x2)
        int copyHeaderY = ry;
        ry += secHeaderH + secHeaderGap;
        Rect copyLineButton = new Rect(rInnerX, ry, colW, btnH);
        Rect copyAllButton = new Rect(col2X, ry, col2W, btnH);
        ry += btnH;

        int divider2Y = ry + dividerSpace / 2;
        ry += dividerSpace;

        // Section 3: 快捷操作 (1x2)
        int actionHeaderY = ry;
        ry += secHeaderH + secHeaderGap;
        Rect clearLineButton = new Rect(rInnerX, ry, colW, btnH);
        Rect collapseButton = new Rect(col2X, ry, col2W, btnH);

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
                gradientMode,
                showLabels,
                showRecent,
                doneTop,
                centerButtonZone,
                signSafeZone,
                leftPanel,
                leftTitleX,
                leftTitleY,
                modeSwitch,
                solidTab,
                gradientTab,
                svBox,
                hueSlider,
                gradStartSlot,
                gradSwapButton,
                gradEndSlot,
                gradEditingLabelY,
                gradPreviewBar,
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
                styleHeaderY,
                styleButtons,
                divider1Y,
                copyHeaderY,
                copyLineButton,
                copyAllButton,
                divider2Y,
                actionHeaderY,
                clearLineButton,
                collapseButton,
                previewBar,
                togglePill,
                centerX,
                toastBottomY
        );
    }

    private static Rect computePreviewBar(int screenWidth, boolean hangingSign, Rect leftPanel, Rect rightPanel) {
        // With the title lifted to y=22..31 when live preview is enabled:
        // Plain sign top is 66 -> preview y=40..58 (h=18, 9px below title, 8px above sign wood top).
        // Hanging sign top is 76 -> preview y=48..66 (h=18, 17px below title, 10px above hanging sign top).
        int signTop = hangingSign ? HANGING_SIGN_TOP : PLAIN_SIGN_TOP;
        int targetGap = hangingSign ? 10 : 8;
        int h = 18;
        int y = signTop - targetGap - h;
        if (y < TITLE_BOTTOM_WITH_PREVIEW + 4) {
            y = TITLE_BOTTOM_WITH_PREVIEW + 4;
            h = Math.max(14, (signTop - MIN_PREVIEW_SIGN_GAP) - y);
        }

        int maxWidth = Math.min(MAX_PREVIEW_WIDTH, Math.max(84, screenWidth - 20));
        if (leftPanel != null && rightPanel != null) {
            int corridor = rightPanel.x() - leftPanel.right() - MIN_PREVIEW_SIDE_GAP * 2;
            maxWidth = Math.min(maxWidth, Math.max(60, corridor));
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
        Arrays.fill(arr, Rect.EMPTY);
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

    public boolean isGradientMode() {
        return gradientMode;
    }

    public boolean showSectionLabels() {
        return showSectionLabels;
    }

    public boolean showRecentRow() {
        return showRecentRow;
    }

    public int doneButtonTop() {
        return doneButtonTop;
    }

    public Rect centerButtonZone() {
        return centerButtonZone;
    }

    public Rect signSafeZone() {
        return signSafeZone;
    }

    public Rect leftPanel() {
        return leftPanel;
    }

    public int leftTitleX() {
        return leftTitleX;
    }

    public int leftTitleY() {
        return leftTitleY;
    }

    public Rect modeSwitch() {
        return modeSwitch;
    }

    public Rect solidTab() {
        return solidTab;
    }

    public Rect gradientTab() {
        return gradientTab;
    }

    public Rect svBox() {
        return svBox;
    }

    public Rect hueSlider() {
        return hueSlider;
    }

    public Rect gradStartSlot() {
        return gradStartSlot;
    }

    public Rect gradSwapButton() {
        return gradSwapButton;
    }

    public Rect gradEndSlot() {
        return gradEndSlot;
    }

    public int gradEditingLabelY() {
        return gradEditingLabelY;
    }

    public Rect gradPreviewBar() {
        return gradPreviewBar;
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

    public int styleHeaderY() {
        return styleHeaderY;
    }

    public Rect[] styleButtons() {
        return styleButtons;
    }

    public int divider1Y() {
        return divider1Y;
    }

    public int copyHeaderY() {
        return copyHeaderY;
    }

    public Rect copyLineButton() {
        return copyLineButton;
    }

    public Rect copyAllButton() {
        return copyAllButton;
    }

    public int divider2Y() {
        return divider2Y;
    }

    public int actionHeaderY() {
        return actionHeaderY;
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

    public int toastCenterX() {
        return toastCenterX;
    }

    public int toastBottomY() {
        return toastBottomY;
    }
}
