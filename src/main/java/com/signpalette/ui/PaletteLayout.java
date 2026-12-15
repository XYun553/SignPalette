package com.signpalette.ui;

import java.util.Arrays;

/**
 * Pure responsive layout calculator for the sign edit overlay with two-tier 2D collision avoidance,
 * automatic compact scaling, scrollable viewport metadata, and a single-side unified tabbed fallback.
 * <p>
 * Layout hierarchy:
 * <ol>
 *   <li><b>Dual side panels above bottom buttons</b> ({@link Mode#FULL} / {@link Mode#COMPACT}):
 *       when both panels sit strictly above {@code bottomButtonsTopY - clearance}, horizontal avoidance
 *       only needs to clear the sign wood safe zone {@code [centerX - 58, centerX + 58]} plus at least
 *       {@value #MIN_SIGN_SIDE_GAP}px gap ({@code ±66px}). On spacious displays, panels still push out
 *       past {@code ±116px} for generous breathing room.</li>
 *   <li><b>Dual side panels extending past bottom buttons</b>: only if vertical space above the bottom
 *       buttons is too short even for a scrollable panel, panels extend downward and strictly avoid the
 *       bottom button exclusion zone {@code [bottomButtons.x - 8, bottomButtons.right + 8]}
 *       (default {@code [centerX - 108, centerX + 108]}).</li>
 *   <li><b>Single-side unified tabbed panel</b> ({@link Mode#UNIFIED_SINGLE}): on extreme narrow screens
 *       or high GUI scales (e.g. {@code 320×180} at 1080p {@code 6x}) where dual panels cannot fit,
 *       a single right-side panel opens with {@code 调色 | 样式} tabs so the user is never locked out.</li>
 * </ol>
 */
public final class PaletteLayout {

    // Vanilla bottom Done/Cancel button zone defaults & gaps
    public static final int CENTER_BUTTON_HALF_WIDTH = 100;
    public static final int MIN_CENTER_GAP = 16;
    public static final int CENTER_SAFE_HALF_WIDTH = CENTER_BUTTON_HALF_WIDTH + MIN_CENTER_GAP; // 116px wide-screen gap
    public static final int BOTTOM_BUTTON_SIDE_GAP = 8; // ±108px when extending below bottomButtonsTopY

    // Sign wood board safe zone (covers 47px plain / 36px hanging board + margin)
    public static final int SIGN_SAFE_HALF_WIDTH = 58;
    public static final int MIN_SIGN_SIDE_GAP = 8;
    public static final int SIGN_CLEAR_HALF_WIDTH = SIGN_SAFE_HALF_WIDTH + MIN_SIGN_SIDE_GAP; // 66px
    private static final int PLAIN_SIGN_HALF_WIDTH = 47;
    private static final int HANGING_SIGN_HALF_WIDTH = 36;
    private static final int PLAIN_SIGN_TOP = 66;
    private static final int HANGING_SIGN_TOP = 76;

    // Vertical clearance & safe margins
    public static final int MIN_DONE_CLEARANCE = 8;
    public static final int MIN_DONE_CLEARANCE_COMPACT = 6;
    public static final int TOP_SAFE_MARGIN = 22;
    public static final int TOP_COMPACT_MARGIN_MAX = 12;
    public static final int TOP_COMPACT_MARGIN_MIN = 8;
    public static final int BOTTOM_SCREEN_MARGIN = 8;
    public static final int BOTTOM_SCREEN_MARGIN_COMPACT = 4;

    // Compact activation thresholds
    public static final int COMPACT_HEIGHT_THRESHOLD = 205;
    public static final int COMPACT_WIDTH_THRESHOLD = 148;

    // Preview bar & toggle pill geometry
    public static final int MIN_PREVIEW_SIDE_GAP = 10;
    public static final int MIN_PREVIEW_SIDE_GAP_COMPACT = 6;
    public static final int MAX_PREVIEW_WIDTH = 196;
    public static final int MIN_PREVIEW_SIGN_GAP = 6;
    public static final int TOGGLE_PILL_EDGE_MARGIN = 6;

    // Title geometry (lifted to y=22 when live preview bar is enabled)
    public static final int TITLE_Y_WITH_PREVIEW = 22;
    public static final int TITLE_HEIGHT = 9;
    public static final int TITLE_BOTTOM_WITH_PREVIEW = TITLE_Y_WITH_PREVIEW + TITLE_HEIGHT; // 31

    // Panel width & height constraints
    public static final int MIN_LEFT_WIDTH = 112;
    public static final int IDEAL_LEFT_WIDTH = 166;
    public static final int MIN_RIGHT_WIDTH = 104;
    public static final int IDEAL_RIGHT_WIDTH = 138;
    public static final int MIN_UNIFIED_WIDTH = 86;
    public static final int ABS_MIN_UNIFIED_WIDTH = 68;
    public static final int IDEAL_UNIFIED_WIDTH = 142;
    public static final int STYLE_BUTTON_COUNT = 6;
    public static final int MIN_SCROLLABLE_PANEL_HEIGHT = 96;
    public static final int SCROLLBAR_RESERVE = 4;
    public static final int MIN_SV_HEIGHT_COMPACT = 48;
    public static final int MIN_SV_HEIGHT_UNIFIED = 44;

    public enum Mode {
        FULL,
        COMPACT,
        UNIFIED_SINGLE,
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

        public Rect offsetY(int dy) {
            if (dy == 0 || isEmpty()) {
                return this;
            }
            return new Rect(x, y + dy, width, height);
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
    private final Rect signBoardRect;

    // Unified single-side panel (populated only in Mode.UNIFIED_SINGLE)
    private final Rect unifiedPanel;
    private final Rect unifiedTabSwitch;
    private final Rect unifiedPaletteTab;
    private final Rect unifiedStyleTab;
    private final Rect unifiedCollapseButton;
    private final int unifiedDividerY;

    // Left / Palette panel & scrollable viewport
    private final Rect leftPanel;
    private final Rect leftViewport;
    private final int leftContentHeight;
    private final int leftMaxScroll;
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

    // Right / Style panel & scrollable viewport (3 grouped sections, 2-column grid)
    private final Rect rightPanel;
    private final Rect rightViewport;
    private final int rightContentHeight;
    private final int rightMaxScroll;
    private final int styleHeaderY;
    private final Rect[] styleButtons;
    private final int divider1Y;
    private final int copyHeaderY;
    private final Rect copyLineButton;
    private final Rect copyAllButton;
    private final int divider2Y;
    private final int actionHeaderY;
    private final Rect centerTextButton;
    private final Rect clearLineButton;
    private final Rect formatMemoryButton;
    private final Rect collapseButton;

    // Floating center / top elements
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
            Rect signBoardRect,
            Rect unifiedPanel,
            Rect unifiedTabSwitch,
            Rect unifiedPaletteTab,
            Rect unifiedStyleTab,
            Rect unifiedCollapseButton,
            int unifiedDividerY,
            Rect leftPanel,
            Rect leftViewport,
            int leftContentHeight,
            int leftMaxScroll,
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
            Rect rightViewport,
            int rightContentHeight,
            int rightMaxScroll,
            int styleHeaderY,
            Rect[] styleButtons,
            int divider1Y,
            int copyHeaderY,
            Rect copyLineButton,
            Rect copyAllButton,
            int divider2Y,
            int actionHeaderY,
            Rect centerTextButton,
            Rect clearLineButton,
            Rect formatMemoryButton,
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
        this.signBoardRect = signBoardRect;
        this.unifiedPanel = unifiedPanel;
        this.unifiedTabSwitch = unifiedTabSwitch;
        this.unifiedPaletteTab = unifiedPaletteTab;
        this.unifiedStyleTab = unifiedStyleTab;
        this.unifiedCollapseButton = unifiedCollapseButton;
        this.unifiedDividerY = unifiedDividerY;
        this.leftPanel = leftPanel;
        this.leftViewport = leftViewport;
        this.leftContentHeight = leftContentHeight;
        this.leftMaxScroll = leftMaxScroll;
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
        this.rightViewport = rightViewport;
        this.rightContentHeight = rightContentHeight;
        this.rightMaxScroll = rightMaxScroll;
        this.styleHeaderY = styleHeaderY;
        this.styleButtons = styleButtons;
        this.divider1Y = divider1Y;
        this.copyHeaderY = copyHeaderY;
        this.copyLineButton = copyLineButton;
        this.copyAllButton = copyAllButton;
        this.divider2Y = divider2Y;
        this.actionHeaderY = actionHeaderY;
        this.centerTextButton = centerTextButton;
        this.clearLineButton = clearLineButton;
        this.formatMemoryButton = formatMemoryButton;
        this.collapseButton = collapseButton;
        this.previewBar = previewBar;
        this.togglePill = togglePill;
        this.toastCenterX = toastCenterX;
        this.toastBottomY = toastBottomY;
    }

    /**
     * Default vanilla Done button rectangle when no live screen widgets are supplied.
     */
    public static Rect defaultBottomButtonsBounds(int screenWidth, int screenHeight) {
        int centerX = screenWidth / 2;
        int doneTop = screenHeight / 4 + 144;
        return new Rect(centerX - CENTER_BUTTON_HALF_WIDTH, doneTop, CENTER_BUTTON_HALF_WIDTH * 2, 20);
    }

    /**
     * Convenience overload defaulting to solid color mode and vanilla Done button bounds.
     */
    public static PaletteLayout compute(int screenWidth, int screenHeight, boolean hangingSign, boolean userCollapsed) {
        return compute(screenWidth, screenHeight, hangingSign, userCollapsed, false,
                defaultBottomButtonsBounds(screenWidth, screenHeight));
    }

    /**
     * Convenience overload defaulting to vanilla Done button bounds.
     */
    public static PaletteLayout compute(
            int screenWidth,
            int screenHeight,
            boolean hangingSign,
            boolean userCollapsed,
            boolean gradientMode
    ) {
        return compute(screenWidth, screenHeight, hangingSign, userCollapsed, gradientMode,
                defaultBottomButtonsBounds(screenWidth, screenHeight));
    }

    /**
     * Convenience overload accepting a dynamically measured {@code bottomButtonsTopY} with vanilla 200px width.
     */
    public static PaletteLayout compute(
            int screenWidth,
            int screenHeight,
            boolean hangingSign,
            boolean userCollapsed,
            boolean gradientMode,
            int bottomButtonsTopY
    ) {
        int centerX = screenWidth / 2;
        Rect bounds = new Rect(centerX - CENTER_BUTTON_HALF_WIDTH, bottomButtonsTopY, CENTER_BUTTON_HALF_WIDTH * 2, 20);
        return compute(screenWidth, screenHeight, hangingSign, userCollapsed, gradientMode, bounds);
    }

    /**
     * Computes a responsive, non-overlapping layout for the given GUI dimensions, sign type, picker mode,
     * and dynamically measured bottom button bounding box (Done / Cancel).
     */
    public static PaletteLayout compute(
            int screenWidth,
            int screenHeight,
            boolean hangingSign,
            boolean userCollapsed,
            boolean gradientMode,
            Rect bottomButtonsBounds
    ) {
        int centerX = screenWidth / 2;
        Rect centerButtonZone = (bottomButtonsBounds == null || bottomButtonsBounds.isEmpty())
                ? defaultBottomButtonsBounds(screenWidth, screenHeight)
                : bottomButtonsBounds;
        int doneTop = centerButtonZone.y();

        int signBoardHalfW = hangingSign ? HANGING_SIGN_HALF_WIDTH : PLAIN_SIGN_HALF_WIDTH;
        int signTop = hangingSign ? HANGING_SIGN_TOP : PLAIN_SIGN_TOP;
        int signBottom = hangingSign ? 148 : 168;
        Rect signBoardRect = new Rect(centerX - signBoardHalfW, signTop, signBoardHalfW * 2, signBottom - signTop);
        Rect signSafeZone = new Rect(centerX - SIGN_SAFE_HALF_WIDTH, signTop, SIGN_SAFE_HALF_WIDTH * 2, signBottom - signTop);

        boolean tightScreen = screenWidth <= 460 || screenHeight <= 260;
        int pillW = Math.min(tightScreen ? 74 : 80, Math.max(52, screenWidth - TOGGLE_PILL_EDGE_MARGIN * 2));
        int pillH = tightScreen ? 16 : 18;
        int pillX = clampInt(screenWidth - pillW - TOGGLE_PILL_EDGE_MARGIN, TOGGLE_PILL_EDGE_MARGIN,
                Math.max(TOGGLE_PILL_EDGE_MARGIN, screenWidth - pillW - TOGGLE_PILL_EDGE_MARGIN));
        int pillY = tightScreen ? 6 : 10;
        Rect togglePill = new Rect(pillX, pillY, pillW, pillH);

        int toastMaxBottom = Math.min(screenHeight - 6, doneTop - 6);
        int toastBottomY = Math.max(28, Math.min(toastMaxBottom, Math.max(signBottom + 16, toastMaxBottom)));

        // --- Tier 1: Dual side panels strictly above bottomButtonsTopY - clearance ---
        int aboveDoneFullBottom = Math.min(screenHeight - BOTTOM_SCREEN_MARGIN, doneTop - MIN_DONE_CLEARANCE);
        int aboveDoneCompactBottom = Math.min(screenHeight - BOTTOM_SCREEN_MARGIN_COMPACT, doneTop - MIN_DONE_CLEARANCE_COMPACT);

        int signLeftHardRight = centerX - SIGN_CLEAR_HALF_WIDTH;
        int signRightHardLeft = centerX + SIGN_CLEAR_HALF_WIDTH;
        int wideLeftHardRight = Math.min(centerX - CENTER_SAFE_HALF_WIDTH, centerButtonZone.x() - MIN_CENTER_GAP);
        int wideRightHardLeft = Math.max(centerX + CENTER_SAFE_HALF_WIDTH, centerButtonZone.right() + MIN_CENTER_GAP);
        int btnLeftHardRight = Math.min(centerX - (CENTER_BUTTON_HALF_WIDTH + BOTTOM_BUTTON_SIDE_GAP),
                centerButtonZone.x() - BOTTOM_BUTTON_SIDE_GAP);
        int btnRightHardLeft = Math.max(centerX + (CENTER_BUTTON_HALF_WIDTH + BOTTOM_BUTTON_SIDE_GAP),
                centerButtonZone.right() + BOTTOM_BUTTON_SIDE_GAP);

        int minOuterMargin = 4;
        int signLeftMaxAvail = signLeftHardRight - minOuterMargin;
        int signRightMaxAvail = (screenWidth - minOuterMargin) - signRightHardLeft;

        int compactTopMargin = chooseCompactTopMargin(aboveDoneCompactBottom);
        int aboveDoneCompactAvailH = aboveDoneCompactBottom - compactTopMargin;

        boolean canDualAboveDone = signLeftMaxAvail >= MIN_LEFT_WIDTH
                && signRightMaxAvail >= MIN_RIGHT_WIDTH
                && aboveDoneCompactAvailH >= MIN_SCROLLABLE_PANEL_HEIGHT;

        // --- Tier 2: Dual side panels extending below bottomButtonsTopY (horizontal avoidance ±108px) ---
        int fullHeightHardBottom = screenHeight - BOTTOM_SCREEN_MARGIN_COMPACT;
        int fullHeightAvail = fullHeightHardBottom - TOP_COMPACT_MARGIN_MIN;
        int btnLeftMaxAvail = btnLeftHardRight - minOuterMargin;
        int btnRightMaxAvail = (screenWidth - minOuterMargin) - btnRightHardLeft;

        boolean canDualBesideButtons = !canDualAboveDone
                && btnLeftMaxAvail >= MIN_LEFT_WIDTH
                && btnRightMaxAvail >= MIN_RIGHT_WIDTH
                && fullHeightAvail >= MIN_SCROLLABLE_PANEL_HEIGHT;

        if (canDualAboveDone || canDualBesideButtons) {
            return buildDualPanelLayout(
                    screenWidth,
                    screenHeight,
                    hangingSign,
                    userCollapsed,
                    gradientMode,
                    centerX,
                    doneTop,
                    centerButtonZone,
                    signSafeZone,
                    signBoardRect,
                    togglePill,
                    toastBottomY,
                    canDualAboveDone,
                    aboveDoneFullBottom,
                    aboveDoneCompactBottom,
                    fullHeightHardBottom,
                    wideLeftHardRight,
                    wideRightHardLeft,
                    canDualAboveDone ? signLeftHardRight : btnLeftHardRight,
                    canDualAboveDone ? signRightHardLeft : btnRightHardLeft
            );
        }

        // --- Tier 3: Single-side unified tabbed panel (调色 | 样式) — prevents lock-out on 6x / tiny windows ---
        PaletteLayout unified = tryBuildUnifiedLayout(
                screenWidth,
                screenHeight,
                hangingSign,
                userCollapsed,
                gradientMode,
                centerX,
                doneTop,
                centerButtonZone,
                signSafeZone,
                signBoardRect,
                togglePill,
                toastBottomY,
                aboveDoneCompactBottom,
                fullHeightHardBottom,
                btnRightHardLeft
        );
        if (unified != null) {
            return unified;
        }

        // Impossible viewport (e.g. < 150×90): graceful auto-collapse fallback
        Rect preview = computePreviewBar(screenWidth, hangingSign, null, null, null, true);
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
                signBoardRect,
                Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, -1,
                Rect.EMPTY, Rect.EMPTY, 0, 0,
                0, 0, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY,
                Rect.EMPTY, Rect.EMPTY,
                Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, -1, Rect.EMPTY,
                Rect.EMPTY, Rect.EMPTY, Rect.EMPTY,
                0, Rect.EMPTY, 2,
                0, Rect.EMPTY, 2,
                Rect.EMPTY, Rect.EMPTY, 0, 0,
                0, emptyStyleButtons(),
                0, 0, Rect.EMPTY, Rect.EMPTY,
                0, 0, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY,
                preview,
                togglePill,
                centerX,
                toastBottomY
        );
    }

    private static PaletteLayout buildDualPanelLayout(
            int screenWidth,
            int screenHeight,
            boolean hangingSign,
            boolean userCollapsed,
            boolean gradientMode,
            int centerX,
            int doneTop,
            Rect centerButtonZone,
            Rect signSafeZone,
            Rect signBoardRect,
            Rect togglePill,
            int toastBottomY,
            boolean aboveDone,
            int aboveDoneFullBottom,
            int aboveDoneCompactBottom,
            int fullHeightHardBottom,
            int wideLeftHardRight,
            int wideRightHardLeft,
            int hardLeftRight,
            int hardRightLeft
    ) {
        int wideLeftSpace = wideLeftHardRight - 12;
        int wideRightSpace = (screenWidth - 12) - wideRightHardLeft;
        int fullAvailH = aboveDone ? (aboveDoneFullBottom - TOP_SAFE_MARGIN) : (screenHeight - BOTTOM_SCREEN_MARGIN - TOP_SAFE_MARGIN);

        // Decide outer margin gracefully
        int maxSideWith5 = Math.min(hardLeftRight - 5, (screenWidth - 5) - hardRightLeft);
        int maxSideWith12 = Math.min(hardLeftRight - 12, (screenWidth - 12) - hardRightLeft);
        boolean spaciousHorizontal = wideLeftSpace >= IDEAL_LEFT_WIDTH && wideRightSpace >= IDEAL_RIGHT_WIDTH;
        boolean spaciousVertical = fullAvailH > COMPACT_HEIGHT_THRESHOLD;
        boolean compact = !spaciousVertical
                || Math.min(hardLeftRight - 4, (screenWidth - 4) - hardRightLeft) <= COMPACT_WIDTH_THRESHOLD
                || (!spaciousHorizontal && maxSideWith12 <= COMPACT_WIDTH_THRESHOLD);
        Mode mode = compact ? Mode.COMPACT : Mode.FULL;

        int outerMargin;
        if (!compact) {
            outerMargin = 12;
        } else if (spaciousHorizontal) {
            outerMargin = 10;
        } else if (maxSideWith5 >= 132) {
            outerMargin = 5;
        } else {
            outerMargin = 4;
        }

        // Preserve generous ±116px wide-screen clearance whenever ideal panels still fit outside it
        boolean useWideExclusion = (wideLeftHardRight - outerMargin) >= IDEAL_LEFT_WIDTH
                && ((screenWidth - outerMargin) - wideRightHardLeft) >= IDEAL_RIGHT_WIDTH;
        int effLeftHardRight = useWideExclusion ? wideLeftHardRight : hardLeftRight;
        int effRightHardLeft = useWideExclusion ? wideRightHardLeft : hardRightLeft;

        int leftSpace = effLeftHardRight - outerMargin;
        int rightSpace = (screenWidth - outerMargin) - effRightHardLeft;

        // Leave a bit of extra corridor around the sign board when we have slightly more than compact width
        int leftW;
        int rightW;
        if (useWideExclusion) {
            leftW = clampInt(leftSpace, MIN_LEFT_WIDTH, IDEAL_LEFT_WIDTH);
            rightW = clampInt(rightSpace, MIN_RIGHT_WIDTH, IDEAL_RIGHT_WIDTH);
        } else {
            int maxLeftTarget = leftSpace >= 166 ? 162 : (leftSpace >= 142 ? 138 : leftSpace);
            int maxRightTarget = rightSpace >= 150 ? IDEAL_RIGHT_WIDTH : (rightSpace >= 142 ? 134 : rightSpace);
            leftW = clampInt(maxLeftTarget, MIN_LEFT_WIDTH, Math.min(IDEAL_LEFT_WIDTH, leftSpace));
            rightW = clampInt(maxRightTarget, MIN_RIGHT_WIDTH, Math.min(IDEAL_RIGHT_WIDTH, rightSpace));
        }

        int leftX;
        int rightX;
        if (useWideExclusion) {
            int extraSymmetric = Math.min(leftSpace - leftW, rightSpace - rightW);
            int extraGap = Math.min(22, extraSymmetric / 6);
            leftX = Math.max(outerMargin, effLeftHardRight - extraGap - leftW);
            rightX = Math.min(screenWidth - outerMargin - rightW, effRightHardLeft + extraGap);
        } else {
            // Anchor toward outer edges so the central sign & live preview bar get the widest corridor
            leftX = outerMargin;
            rightX = screenWidth - outerMargin - rightW;
            // On mildly tight displays (e.g. 512×288), don't leave panels stranded further than ±116+22 if room exists
            int maxLeftX = Math.min(effLeftHardRight - leftW, Math.max(outerMargin, wideLeftHardRight - leftW));
            int minRightX = Math.max(effRightHardLeft, Math.min(screenWidth - outerMargin - rightW, wideRightHardLeft));
            if (leftX < maxLeftX) {
                leftX = maxLeftX;
            }
            if (rightX > minRightX) {
                rightX = minRightX;
            }
        }

        // Final hard clamp enforcing horizontal exclusion invariant
        if (leftX + leftW > effLeftHardRight) {
            leftW = Math.max(MIN_LEFT_WIDTH, effLeftHardRight - leftX);
        }
        if (rightX < effRightHardLeft) {
            rightX = effRightHardLeft;
            rightW = Math.min(rightW, screenWidth - outerMargin - rightX);
        }

        int maxBottom = aboveDone
                ? (compact ? aboveDoneCompactBottom : aboveDoneFullBottom)
                : fullHeightHardBottom;
        int topMargin = compact ? chooseCompactTopMargin(maxBottom) : TOP_SAFE_MARGIN;
        // Prefer clearing top-left HUD (y >= 22) whenever full panel height comfortably fits below it
        int hudAvailH = maxBottom - TOP_SAFE_MARGIN;
        int availH = Math.max(MIN_SCROLLABLE_PANEL_HEIGHT, maxBottom - topMargin);

        // Compute left palette content geometry (header is sticky; body scrolls only when taller than availH)
        LeftMetrics lm = measureLeftPanel(leftW, availH, compact, gradientMode, false);
        int leftPanelH = Math.min(lm.totalHeight, availH);
        boolean leftScrolls = lm.totalHeight > availH;

        // Compute right style panel geometry
        RightMetrics rm = measureRightPanel(rightW, availH, leftPanelH, compact, false);
        int rightPanelH = Math.min(rm.totalHeight, availH);
        boolean rightScrolls = rm.totalHeight > availH;

        // If both panels fit comfortably with y >= TOP_SAFE_MARGIN and aboveDoneFullBottom (8px above Done), use it
        int effectiveTopMargin = topMargin;
        int effectiveMaxBottom = maxBottom;
        if (aboveDone) {
            int tallPanel = Math.max(leftPanelH, rightPanelH);
            if (!leftScrolls && !rightScrolls && tallPanel <= aboveDoneFullBottom - TOP_SAFE_MARGIN) {
                effectiveTopMargin = TOP_SAFE_MARGIN;
                effectiveMaxBottom = aboveDoneFullBottom;
            } else if (!leftScrolls && !rightScrolls && tallPanel <= hudAvailH) {
                effectiveTopMargin = TOP_SAFE_MARGIN;
            }
        }

        int targetCenterY = (effectiveTopMargin + effectiveMaxBottom) / 2 - (compact ? 1 : 4);
        int leftY = placeVertically(targetCenterY, leftPanelH, effectiveTopMargin, effectiveMaxBottom);
        int rightY = placeVertically(leftY + leftPanelH / 2, rightPanelH, effectiveTopMargin, effectiveMaxBottom);

        Rect leftPanel = new Rect(leftX, leftY, leftW, leftPanelH);
        LeftBuilt lb = layoutLeftPanel(leftPanel, lm, leftScrolls, gradientMode);

        Rect rightPanel = new Rect(rightX, rightY, rightW, rightPanelH);
        RightBuilt rb = layoutRightPanel(rightPanel, rm, rightScrolls, compact);

        boolean panelsVisible = !userCollapsed;
        Rect previewBar = computePreviewBar(
                screenWidth,
                hangingSign,
                panelsVisible ? leftPanel : null,
                panelsVisible ? rightPanel : null,
                null,
                compact
        );

        return new PaletteLayout(
                mode,
                true,
                panelsVisible,
                compact,
                gradientMode,
                lm.showLabels,
                lm.showRecent,
                doneTop,
                centerButtonZone,
                signSafeZone,
                signBoardRect,
                Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY, -1,
                leftPanel,
                lb.viewport,
                lb.contentHeight,
                lb.maxScroll,
                lb.titleX,
                lb.titleY,
                lb.modeSwitch,
                lb.solidTab,
                lb.gradientTab,
                lb.svBox,
                lb.hueSlider,
                lb.gradStartSlot,
                lb.gradSwapButton,
                lb.gradEndSlot,
                lb.gradEditingLabelY,
                lb.gradPreviewBar,
                lb.colorPreview,
                lb.hexInput,
                lb.insertButton,
                lb.presetLabelY,
                lb.presetGrid,
                lm.presetGap,
                lb.recentLabelY,
                lb.recentRow,
                lm.recentGap,
                rightPanel,
                rb.viewport,
                rb.contentHeight,
                rb.maxScroll,
                rb.styleHeaderY,
                rb.styleButtons,
                rb.divider1Y,
                rb.copyHeaderY,
                rb.copyLineButton,
                rb.copyAllButton,
                rb.divider2Y,
                rb.actionHeaderY,
                rb.centerTextButton,
                rb.clearLineButton,
                rb.formatMemoryButton,
                rb.collapseButton,
                previewBar,
                togglePill,
                centerX,
                toastBottomY
        );
    }

    private static PaletteLayout tryBuildUnifiedLayout(
            int screenWidth,
            int screenHeight,
            boolean hangingSign,
            boolean userCollapsed,
            boolean gradientMode,
            int centerX,
            int doneTop,
            Rect centerButtonZone,
            Rect signSafeZone,
            Rect signBoardRect,
            Rect togglePill,
            int toastBottomY,
            int aboveDoneCompactBottom,
            int fullHeightHardBottom,
            int btnRightHardLeft
    ) {
        int outerMargin = screenWidth <= 340 ? 3 : 4;
        int topMargin = screenHeight <= 190 ? 6 : chooseCompactTopMargin(aboveDoneCompactBottom);
        boolean aboveDone = (aboveDoneCompactBottom - topMargin) >= MIN_SCROLLABLE_PANEL_HEIGHT;
        int maxBottom = aboveDone ? aboveDoneCompactBottom : fullHeightHardBottom;
        int availH = maxBottom - topMargin;
        if (availH < 80) {
            return null;
        }

        // Determine rightmost safe edge for the single unified panel without overlapping sign wood or Done button
        int rightEdge = screenWidth - outerMargin;
        int panelLeftLimit;
        if (!aboveDone) {
            panelLeftLimit = Math.max(btnRightHardLeft, signSafeZone.right() + 4);
        } else if (rightEdge - (centerX + SIGN_CLEAR_HALF_WIDTH) >= MIN_UNIFIED_WIDTH) {
            panelLeftLimit = centerX + SIGN_CLEAR_HALF_WIDTH;
        } else if (rightEdge - (signSafeZone.right() + 4) >= MIN_UNIFIED_WIDTH) {
            panelLeftLimit = signSafeZone.right() + 4;
        } else if (rightEdge - (signSafeZone.right() + 2) >= ABS_MIN_UNIFIED_WIDTH) {
            panelLeftLimit = signSafeZone.right() + 2;
        } else {
            // Extreme sub-270px fallback: keep clear of actual rendered wood board + 4px gap
            panelLeftLimit = signBoardRect.right() + 4;
        }

        int availW = rightEdge - panelLeftLimit;
        if (availW < ABS_MIN_UNIFIED_WIDTH) {
            return null;
        }

        int panelW = clampInt(availW, ABS_MIN_UNIFIED_WIDTH, IDEAL_UNIFIED_WIDTH);
        int panelX = rightEdge - panelW;

        int pad = panelW < 106 ? 4 : 5;
        int tabBarH = 14;
        int tabBottomGap = 3;
        int dividerToBody = 3;
        int stickyHeaderTotal = pad + tabBarH + tabBottomGap + 1 + dividerToBody;
        int maxViewportH = Math.max(48, availH - stickyHeaderTotal - pad);

        // Measure both tab pages inside the unified width
        LeftMetrics lm = measureLeftPanel(panelW, maxViewportH + pad * 2, true, gradientMode, true);
        RightMetrics rm = measureRightPanel(panelW, maxViewportH + pad * 2, maxViewportH + pad * 2, true, true);

        int desiredBodyH = Math.max(lm.bodyHeight, rm.bodyHeight);
        int viewportH = Math.min(desiredBodyH, maxViewportH);
        int panelH = stickyHeaderTotal + viewportH + pad;
        int panelY = placeVertically((topMargin + maxBottom) / 2, panelH, topMargin, maxBottom);

        Rect unifiedPanel = new Rect(panelX, panelY, panelW, panelH);
        int innerX = panelX + pad;
        int innerW = panelW - pad * 2;
        int tabY = panelY + pad;

        int closeW = panelW < 92 ? 12 : 14;
        int tabGap = 2;
        int switchW = Math.max(40, innerW - closeW - tabGap);
        Rect unifiedTabSwitch = new Rect(innerX, tabY, switchW, tabBarH);
        int half = switchW / 2;
        Rect unifiedPaletteTab = new Rect(innerX, tabY, half, tabBarH);
        Rect unifiedStyleTab = new Rect(innerX + half, tabY, switchW - half, tabBarH);
        Rect unifiedCollapseButton = new Rect(unifiedTabSwitch.right() + tabGap, tabY,
                Math.max(10, innerX + innerW - (unifiedTabSwitch.right() + tabGap)), tabBarH);
        int unifiedDividerY = tabY + tabBarH + tabBottomGap;

        int bodyTop = unifiedDividerY + 1 + dividerToBody;
        Rect bodyViewport = new Rect(panelX + 1, bodyTop, Math.max(1, panelW - 2), Math.max(1, panelY + panelH - pad - bodyTop));

        boolean leftScrolls = lm.bodyHeight > bodyViewport.height();
        boolean rightScrolls = rm.bodyHeight > bodyViewport.height();

        LeftBuilt lb = layoutUnifiedPaletteBody(panelX, panelW, pad, bodyViewport, lm, leftScrolls, gradientMode);
        RightBuilt rb = layoutUnifiedStyleBody(panelX, panelW, pad, bodyViewport, rm, rightScrolls);

        boolean panelsVisible = !userCollapsed;
        Rect previewBar = computePreviewBar(
                screenWidth,
                hangingSign,
                null,
                null,
                panelsVisible ? unifiedPanel : null,
                true
        );

        return new PaletteLayout(
                Mode.UNIFIED_SINGLE,
                true,
                panelsVisible,
                true,
                gradientMode,
                false,
                lm.showRecent,
                doneTop,
                centerButtonZone,
                signSafeZone,
                signBoardRect,
                unifiedPanel,
                unifiedTabSwitch,
                unifiedPaletteTab,
                unifiedStyleTab,
                unifiedCollapseButton,
                unifiedDividerY,
                Rect.EMPTY,
                lb.viewport,
                lb.contentHeight,
                lb.maxScroll,
                lb.titleX,
                lb.titleY,
                lb.modeSwitch,
                lb.solidTab,
                lb.gradientTab,
                lb.svBox,
                lb.hueSlider,
                lb.gradStartSlot,
                lb.gradSwapButton,
                lb.gradEndSlot,
                lb.gradEditingLabelY,
                lb.gradPreviewBar,
                lb.colorPreview,
                lb.hexInput,
                lb.insertButton,
                lb.presetLabelY,
                lb.presetGrid,
                lm.presetGap,
                lb.recentLabelY,
                lb.recentRow,
                lm.recentGap,
                Rect.EMPTY,
                rb.viewport,
                rb.contentHeight,
                rb.maxScroll,
                rb.styleHeaderY,
                rb.styleButtons,
                rb.divider1Y,
                rb.copyHeaderY,
                rb.copyLineButton,
                rb.copyAllButton,
                rb.divider2Y,
                rb.actionHeaderY,
                rb.centerTextButton,
                rb.clearLineButton,
                rb.formatMemoryButton,
                rb.collapseButton,
                previewBar,
                togglePill,
                centerX,
                toastBottomY
        );
    }

    private static int chooseCompactTopMargin(int maxBottom) {
        if (maxBottom - TOP_SAFE_MARGIN > COMPACT_HEIGHT_THRESHOLD) {
            return TOP_SAFE_MARGIN;
        }
        if (maxBottom - TOP_COMPACT_MARGIN_MAX >= 186) {
            return TOP_COMPACT_MARGIN_MAX;
        }
        if (maxBottom - 10 >= 182) {
            return 10;
        }
        return TOP_COMPACT_MARGIN_MIN;
    }

    private record LeftMetrics(
            int pad,
            int gap,
            int headerH,
            int svH,
            int hueH,
            int gradSlotH,
            int gradHintH,
            int gradBarH,
            int hexRowH,
            boolean stackedHexAction,
            int presetCellH,
            int presetGap,
            int presetGridH,
            boolean showLabels,
            boolean showRecent,
            int recentH,
            int recentGap,
            int bodyHeight,
            int totalHeight
    ) {
    }

    private record LeftBuilt(
            Rect viewport,
            int contentHeight,
            int maxScroll,
            int titleX,
            int titleY,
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
            int recentLabelY,
            Rect recentRow
    ) {
    }

    private static LeftMetrics measureLeftPanel(
            int panelW,
            int budgetH,
            boolean compact,
            boolean gradientMode,
            boolean unifiedBody
    ) {
        boolean ultraNarrow = panelW < 108;
        boolean tightWidth = panelW < 134;
        boolean showLabels = !unifiedBody && !compact && budgetH >= 232 && (!gradientMode || budgetH >= 274);

        int pad = unifiedBody ? (ultraNarrow ? 4 : 5)
                : (tightWidth ? 5 : (compact ? 6 : (showLabels ? 9 : 8)));
        int gap = unifiedBody ? 3 : (compact ? (gradientMode ? 3 : 4) : (showLabels ? 5 : 4));
        int headerH = unifiedBody ? 13 : (compact ? (gradientMode ? 13 : 14) : 15);
        int hueH = unifiedBody ? 7 : (compact ? (gradientMode ? 7 : 8) : 9);
        int hexRowH = unifiedBody ? 14 : (compact ? 15 : 17);
        int presetGap = compact ? 2 : (showLabels ? 3 : 2);
        int recentGap = compact ? 2 : 3;

        // When unified panel is very narrow in gradient mode, stack "应用渐变" below Hex input so text never clips
        boolean stackedHexAction = unifiedBody && gradientMode && (panelW - pad * 2) < 98;
        int hexBlockH = stackedHexAction ? (hexRowH + 2 + hexRowH) : hexRowH;

        int presetCellH;
        boolean showRecent;
        int recentH;
        int gradSlotH = 0;
        int gradHintH = 0;
        int gradBarH = 0;
        int gradExtraH = 0;

        if (gradientMode) {
            presetCellH = compact ? 9 : (budgetH >= 232 ? 11 : 10);
            showRecent = !unifiedBody && budgetH >= 236;
            recentH = showRecent ? 10 : 0;
            gradSlotH = unifiedBody ? 14 : (compact ? 14 : 17);
            gradHintH = (!unifiedBody && budgetH >= 186) ? 8 : 0;
            gradBarH = compact ? 7 : 9;
            gradExtraH = gradSlotH
                    + (gradHintH > 0 ? 1 + gradHintH + 2 : gap)
                    + gradBarH + gap;
        } else {
            presetCellH = unifiedBody ? 9 : (compact ? (budgetH >= 184 ? 10 : 9) : (showLabels ? 13 : 11));
            showRecent = true;
            recentH = unifiedBody ? 8 : (compact ? 9 : 11);
        }

        int presetGridH = presetCellH * 4 + presetGap * 3;
        int presetLabelOverhead = showLabels ? (8 + 2) : 0;
        int recentLabelOverhead = (showLabels && showRecent) ? (8 + 2) : 0;
        int recentBlockH = showRecent ? (gap + recentLabelOverhead + recentH) : 0;

        int fixedBodyH = (unifiedBody ? (headerH + gap) : 0)
                + gap // below SV
                + hueH + gap
                + gradExtraH
                + hexBlockH + gap
                + presetLabelOverhead
                + presetGridH
                + recentBlockH;

        int chromeH = unifiedBody ? (pad * 2) : (pad * 2 + headerH + gap);
        int minSvH = unifiedBody ? MIN_SV_HEIGHT_UNIFIED : MIN_SV_HEIGHT_COMPACT;
        int maxSvH = gradientMode
                ? (budgetH >= 236 ? 66 : (compact ? 52 : 56))
                : (showLabels ? 82 : (compact ? 56 : 68));

        // If gradient hint line alone pushes a ~180px compact dual panel into scrolling, drop hint before scrolling
        if (!unifiedBody && gradientMode && gradHintH > 0 && chromeH + fixedBodyH + minSvH > budgetH) {
            gradHintH = 0;
            gradExtraH = gradSlotH + gap + gradBarH + gap;
            fixedBodyH = gap + hueH + gap + gradExtraH + hexBlockH + gap
                    + presetLabelOverhead + presetGridH + recentBlockH;
        }
        // In compact solid mode, tighten gap 4 -> 3 before dropping into scroll so 384×216 stays zero-scroll
        if (!unifiedBody && !gradientMode && compact && gap > 3 && chromeH + fixedBodyH + minSvH > budgetH) {
            gap = 3;
            chromeH = pad * 2 + headerH + gap;
            recentBlockH = showRecent ? (gap + recentLabelOverhead + recentH) : 0;
            fixedBodyH = gap + hueH + gap + hexBlockH + gap + presetLabelOverhead + presetGridH + recentBlockH;
        }

        int svH = clampInt(budgetH - chromeH - fixedBodyH, minSvH, maxSvH);
        int bodyHeight = fixedBodyH + svH;
        int totalHeight = chromeH + bodyHeight;

        return new LeftMetrics(
                pad, gap, headerH, svH, hueH,
                gradSlotH, gradHintH, gradBarH,
                hexRowH, stackedHexAction,
                presetCellH, presetGap, presetGridH,
                showLabels, showRecent, recentH, recentGap,
                bodyHeight, totalHeight
        );
    }

    private static LeftBuilt layoutLeftPanel(Rect panel, LeftMetrics m, boolean scrollable, boolean gradientMode) {
        int innerX = panel.x() + m.pad;
        int fullInnerW = panel.width() - m.pad * 2;
        int headerY = panel.y() + m.pad;

        boolean tightWidth = panel.width() < 134;
        int switchW = tightWidth ? 48 : 60;
        Rect modeSwitch = new Rect(innerX + fullInnerW - switchW, headerY, switchW, m.headerH);
        int halfSwitch = switchW / 2;
        Rect solidTab = new Rect(modeSwitch.x(), modeSwitch.y(), halfSwitch, m.headerH);
        Rect gradientTab = new Rect(modeSwitch.x() + halfSwitch, modeSwitch.y(), switchW - halfSwitch, m.headerH);
        int titleX = innerX + 1;
        int titleY = headerY + (m.headerH - TITLE_HEIGHT) / 2 + 1;

        int bodyTop = headerY + m.headerH + m.gap;
        int viewportH = Math.max(1, panel.bottom() - m.pad - bodyTop);
        Rect viewport = new Rect(panel.x() + 1, bodyTop, Math.max(1, panel.width() - 2), viewportH);

        int bodyInnerW = Math.max(40, fullInnerW - (scrollable ? SCROLLBAR_RESERVE : 0));
        return populateLeftBody(
                innerX, bodyInnerW, bodyTop, viewport, m, gradientMode,
                titleX, titleY, modeSwitch, solidTab, gradientTab, false
        );
    }

    private static LeftBuilt layoutUnifiedPaletteBody(
            int panelX,
            int panelW,
            int pad,
            Rect viewport,
            LeftMetrics m,
            boolean scrollable,
            boolean gradientMode
    ) {
        int innerX = panelX + pad;
        int bodyInnerW = Math.max(40, panelW - pad * 2 - (scrollable ? SCROLLBAR_RESERVE : 0));
        int ly = viewport.y();

        // Full-width segmented switch (单色 | 渐变) sits at the top of the palette tab body
        Rect modeSwitch = new Rect(innerX, ly, bodyInnerW, m.headerH);
        int halfSwitch = bodyInnerW / 2;
        Rect solidTab = new Rect(modeSwitch.x(), modeSwitch.y(), halfSwitch, m.headerH);
        Rect gradientTab = new Rect(modeSwitch.x() + halfSwitch, modeSwitch.y(), bodyInnerW - halfSwitch, m.headerH);
        ly += m.headerH + m.gap;

        return populateLeftBody(
                innerX, bodyInnerW, ly, viewport, m, gradientMode,
                -1, -1, modeSwitch, solidTab, gradientTab, true
        );
    }

    private static LeftBuilt populateLeftBody(
            int innerX,
            int innerW,
            int startY,
            Rect viewport,
            LeftMetrics m,
            boolean gradientMode,
            int titleX,
            int titleY,
            Rect modeSwitch,
            Rect solidTab,
            Rect gradientTab,
            boolean modeSwitchInBody
    ) {
        boolean tightWidth = innerW < 120;
        int ly = startY;

        Rect svBox = new Rect(innerX, ly, innerW, m.svH);
        ly += m.svH + m.gap;

        Rect hueSlider = new Rect(innerX, ly, innerW, m.hueH);
        ly += m.hueH + m.gap;

        Rect gradStartSlot = Rect.EMPTY;
        Rect gradSwapButton = Rect.EMPTY;
        Rect gradEndSlot = Rect.EMPTY;
        int gradEditingLabelY = -1;
        Rect gradPreviewBar = Rect.EMPTY;

        if (gradientMode) {
            int swapW = innerW < 92 ? 12 : (tightWidth ? 13 : 16);
            int slotGap = tightWidth ? 2 : 3;
            int slotW = Math.max(22, (innerW - swapW - slotGap * 2) / 2);
            gradStartSlot = new Rect(innerX, ly, slotW, m.gradSlotH);
            gradSwapButton = new Rect(gradStartSlot.right() + slotGap, ly, swapW, m.gradSlotH);
            int endX = gradSwapButton.right() + slotGap;
            gradEndSlot = new Rect(endX, ly, Math.max(22, innerX + innerW - endX), m.gradSlotH);
            ly += m.gradSlotH + (m.gradHintH > 0 ? 1 : m.gap);

            if (m.gradHintH > 0) {
                gradEditingLabelY = ly;
                ly += m.gradHintH + 2;
            }
            gradPreviewBar = new Rect(innerX, ly, innerW, m.gradBarH);
            ly += m.gradBarH + m.gap;
        }

        int rowGap = tightWidth ? 2 : 3;
        Rect colorPreview;
        Rect hexInput;
        Rect insertButton;

        if (m.stackedHexAction) {
            int previewW = innerW >= 74 ? m.hexRowH : 0;
            colorPreview = previewW > 0 ? new Rect(innerX, ly, previewW, m.hexRowH) : Rect.EMPTY;
            int hexX = previewW > 0 ? colorPreview.right() + rowGap : innerX;
            hexInput = new Rect(hexX, ly, Math.max(36, innerX + innerW - hexX), m.hexRowH);
            ly += m.hexRowH + 2;
            insertButton = new Rect(innerX, ly, innerW, m.hexRowH);
            ly += m.hexRowH + m.gap;
        } else {
            boolean hidePreview = (gradientMode && tightWidth) || innerW < 92;
            int previewW = hidePreview ? 0 : m.hexRowH;
            int insertW;
            if (gradientMode) {
                insertW = tightWidth ? 44 : 52;
            } else {
                insertW = innerW < 88 ? 24 : (tightWidth ? 28 : 34);
            }
            colorPreview = previewW > 0 ? new Rect(innerX, ly, previewW, m.hexRowH) : Rect.EMPTY;
            int hexX = previewW > 0 ? colorPreview.right() + rowGap : innerX;
            int hexW = Math.max(36, innerX + innerW - hexX - insertW - rowGap);
            hexInput = new Rect(hexX, ly, hexW, m.hexRowH);
            int insX = hexInput.right() + rowGap;
            insertButton = new Rect(insX, ly, Math.max(20, innerX + innerW - insX), m.hexRowH);
            ly += m.hexRowH + m.gap;
        }

        int presetLabelY = ly;
        if (m.showLabels) {
            ly += 8 + 2;
        }
        Rect presetGrid = new Rect(innerX, ly, innerW, m.presetGridH);
        ly += m.presetGridH;

        int recentLabelY = ly;
        Rect recentRow = Rect.EMPTY;
        if (m.showRecent) {
            ly += m.gap;
            recentLabelY = ly;
            if (m.showLabels) {
                ly += 8 + 2;
            }
            recentRow = new Rect(innerX, ly, innerW, m.recentH);
            ly += m.recentH;
        }

        int contentTop = modeSwitchInBody ? modeSwitch.y() : startY;
        int contentHeight = Math.max(0, ly - contentTop);
        int maxScroll = Math.max(0, contentHeight - viewport.height());

        return new LeftBuilt(
                viewport,
                contentHeight,
                maxScroll,
                titleX,
                titleY,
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
                recentLabelY,
                recentRow
        );
    }

    private record RightMetrics(
            int pad,
            int colGap,
            int rowGap,
            int secHeaderH,
            int secHeaderGap,
            int dividerSpace,
            int btnH,
            int bodyHeight,
            int totalHeight
    ) {
    }

    private record RightBuilt(
            Rect viewport,
            int contentHeight,
            int maxScroll,
            int styleHeaderY,
            Rect[] styleButtons,
            int divider1Y,
            int copyHeaderY,
            Rect copyLineButton,
            Rect copyAllButton,
            int divider2Y,
            int actionHeaderY,
            Rect centerTextButton,
            Rect clearLineButton,
            Rect formatMemoryButton,
            Rect collapseButton
    ) {
    }

    private static RightMetrics measureRightPanel(
            int panelW,
            int budgetH,
            int referenceLeftH,
            boolean compact,
            boolean unifiedBody
    ) {
        int pad = unifiedBody ? (panelW < 106 ? 4 : 5)
                : (panelW < 118 ? 5 : (compact ? 6 : 9));
        int colGap = panelW < 96 ? 2 : (panelW < 120 ? 3 : 4);
        int rowGap = unifiedBody ? 2 : (compact ? 3 : (budgetH >= 225 ? 4 : 3));
        int secHeaderH = unifiedBody ? 8 : 9;
        int secHeaderGap = compact ? 2 : 4;
        int dividerSpace = unifiedBody ? 5 : (compact ? 7 : 10);

        int fixedBody = secHeaderH * 3
                + secHeaderGap * 3
                + rowGap * 3
                + dividerSpace * 2;
        int targetBodyH = Math.min(budgetH, referenceLeftH + 8) - pad * 2;
        int idealBtnH = unifiedBody ? 15 : (compact ? 16 : (budgetH >= 228 ? 21 : 18));
        int minBtnH = unifiedBody ? 14 : 15;
        int maxBtnByBudget = (targetBodyH - fixedBody) / 6;
        int btnH = clampInt(Math.min(idealBtnH, maxBtnByBudget), minBtnH, 21);

        int bodyHeight = fixedBody + btnH * 6;
        int totalHeight = pad * 2 + bodyHeight;
        return new RightMetrics(pad, colGap, rowGap, secHeaderH, secHeaderGap, dividerSpace, btnH, bodyHeight, totalHeight);
    }

    private static RightBuilt layoutRightPanel(Rect panel, RightMetrics m, boolean scrollable, boolean compact) {
        int bodyTop = panel.y() + m.pad;
        int viewportH = Math.max(1, panel.height() - m.pad * 2);
        Rect viewport = new Rect(panel.x() + 1, bodyTop, Math.max(1, panel.width() - 2), viewportH);
        int innerX = panel.x() + m.pad;
        int innerW = Math.max(40, panel.width() - m.pad * 2 - (scrollable ? SCROLLBAR_RESERVE : 0));
        return populateRightBody(innerX, innerW, bodyTop, viewport, m, true, compact);
    }

    private static RightBuilt layoutUnifiedStyleBody(int panelX, int panelW, int pad, Rect viewport, RightMetrics m, boolean scrollable) {
        int innerX = panelX + pad;
        int innerW = Math.max(40, panelW - pad * 2 - (scrollable ? SCROLLBAR_RESERVE : 0));
        // Unified panel already exposes its sticky top-right × button; omit duplicate close icon inside body
        return populateRightBody(innerX, innerW, viewport.y(), viewport, m, false, true);
    }

    private static RightBuilt populateRightBody(
            int innerX,
            int innerW,
            int startY,
            Rect viewport,
            RightMetrics m,
            boolean includeHeaderClose,
            boolean compact
    ) {
        int colW = (innerW - m.colGap) / 2;
        int col2X = innerX + colW + m.colGap;
        int col2W = innerW - colW - m.colGap;
        int ry = startY;

        // Section 1: 文本样式 (2×2 + 1×2) with compact top-right × collapse icon in dual-panel mode
        int styleHeaderY = ry;
        Rect collapseButton = Rect.EMPTY;
        if (includeHeaderClose) {
            int closeW = compact ? 13 : 14;
            int closeH = compact ? 10 : 11;
            collapseButton = new Rect(innerX + innerW - closeW, styleHeaderY, closeW, closeH);
        }
        ry += m.secHeaderH + m.secHeaderGap;

        Rect[] styleButtons = new Rect[STYLE_BUTTON_COUNT];
        for (int row = 0; row < 3; row++) {
            styleButtons[row * 2] = new Rect(innerX, ry, colW, m.btnH);
            styleButtons[row * 2 + 1] = new Rect(col2X, ry, col2W, m.btnH);
            ry += m.btnH + (row < 2 ? m.rowGap : 0);
        }

        int divider1Y = ry + m.dividerSpace / 2;
        ry += m.dividerSpace;

        // Section 2: 内容复制 (1×2)
        int copyHeaderY = ry;
        ry += m.secHeaderH + m.secHeaderGap;
        Rect copyLineButton = new Rect(innerX, ry, colW, m.btnH);
        Rect copyAllButton = new Rect(col2X, ry, col2W, m.btnH);
        ry += m.btnH;

        int divider2Y = ry + m.dividerSpace / 2;
        ry += m.dividerSpace;

        // Section 3: 快捷操作 (Row 1: 文字居中 | 清除格式; Row 2: full-width 格式记忆 glass toggle)
        int actionHeaderY = ry;
        ry += m.secHeaderH + m.secHeaderGap;
        Rect centerTextButton = new Rect(innerX, ry, colW, m.btnH);
        Rect clearLineButton = new Rect(col2X, ry, col2W, m.btnH);
        ry += m.btnH + m.rowGap;
        Rect formatMemoryButton = new Rect(innerX, ry, innerW, m.btnH);
        ry += m.btnH;

        int contentHeight = Math.max(0, ry - startY);
        int maxScroll = Math.max(0, contentHeight - viewport.height());

        return new RightBuilt(
                viewport,
                contentHeight,
                maxScroll,
                styleHeaderY,
                styleButtons,
                divider1Y,
                copyHeaderY,
                copyLineButton,
                copyAllButton,
                divider2Y,
                actionHeaderY,
                centerTextButton,
                clearLineButton,
                formatMemoryButton,
                collapseButton
        );
    }

    private static Rect computePreviewBar(
            int screenWidth,
            boolean hangingSign,
            Rect leftPanel,
            Rect rightPanel,
            Rect unifiedRightPanel,
            boolean compact
    ) {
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

        int centerX = screenWidth / 2;
        int sideGap = compact ? MIN_PREVIEW_SIDE_GAP_COMPACT : MIN_PREVIEW_SIDE_GAP;
        int maxWidth = Math.min(MAX_PREVIEW_WIDTH, Math.max(60, screenWidth - 16));

        if (leftPanel != null && !leftPanel.isEmpty() && rightPanel != null && !rightPanel.isEmpty()) {
            int minLeft = leftPanel.right() + sideGap;
            int maxRight = rightPanel.x() - sideGap;
            int corridor = maxRight - minLeft;
            if (corridor <= 0) {
                return Rect.EMPTY;
            }
            // Prefer centering on centerX while strictly honoring sideGap against both panels
            int symHalf = Math.min(centerX - minLeft, maxRight - centerX);
            int centeredW = Math.min(maxWidth, symHalf * 2);
            if (centeredW >= 96 || centeredW >= corridor - 8) {
                int w = Math.max(Math.min(48, corridor), centeredW);
                int x = clampInt(centerX - w / 2, minLeft, maxRight - w);
                return new Rect(x, y, w, h);
            }
            int w = Math.min(maxWidth, corridor);
            int x = minLeft + (corridor - w) / 2;
            return new Rect(x, y, w, h);
        }

        if (unifiedRightPanel != null && !unifiedRightPanel.isEmpty()) {
            int minLeft = 6;
            int maxRight = unifiedRightPanel.x() - MIN_PREVIEW_SIDE_GAP_COMPACT;
            int avail = maxRight - minLeft;
            if (avail <= 0) {
                return Rect.EMPTY;
            }
            int symHalf = Math.min(centerX - minLeft, maxRight - centerX);
            int centeredW = Math.min(maxWidth, Math.max(0, symHalf * 2));
            if (centeredW >= 80) {
                return new Rect(centerX - centeredW / 2, y, centeredW, h);
            }
            int w = Math.min(maxWidth, Math.min(avail, 120));
            int x = clampInt(centerX - w / 2, minLeft, maxRight - w);
            return new Rect(x, y, w, h);
        }

        int x = (screenWidth - maxWidth) / 2;
        return new Rect(x, y, maxWidth, h);
    }

    /**
     * Returns a view of this layout whose left/palette scrollable body controls are shifted upward by
     * {@code scrollPx}. Outer panel and sticky header coordinates remain fixed, and mouse/tooltip
     * coordinates stay in exact screen space.
     */
    public PaletteLayout withLeftScroll(int scrollPx) {
        int clamped = clampInt(scrollPx, 0, leftMaxScroll);
        if (clamped == 0) {
            return this;
        }
        int dy = -clamped;
        boolean shiftModeSwitch = isUnifiedPanel();
        return new PaletteLayout(
                mode, canFitPanels, panelsVisible, compact, gradientMode, showSectionLabels, showRecentRow,
                doneButtonTop, centerButtonZone, signSafeZone, signBoardRect,
                unifiedPanel, unifiedTabSwitch, unifiedPaletteTab, unifiedStyleTab, unifiedCollapseButton, unifiedDividerY,
                leftPanel, leftViewport, leftContentHeight, leftMaxScroll,
                leftTitleX, leftTitleY,
                shiftModeSwitch ? modeSwitch.offsetY(dy) : modeSwitch,
                shiftModeSwitch ? solidTab.offsetY(dy) : solidTab,
                shiftModeSwitch ? gradientTab.offsetY(dy) : gradientTab,
                svBox.offsetY(dy),
                hueSlider.offsetY(dy),
                gradStartSlot.offsetY(dy),
                gradSwapButton.offsetY(dy),
                gradEndSlot.offsetY(dy),
                gradEditingLabelY >= 0 ? gradEditingLabelY + dy : -1,
                gradPreviewBar.offsetY(dy),
                colorPreview.offsetY(dy),
                hexInput.offsetY(dy),
                insertButton.offsetY(dy),
                presetLabelY + dy,
                presetGrid.offsetY(dy),
                presetGap,
                recentLabelY + dy,
                recentRow.offsetY(dy),
                recentGap,
                rightPanel, rightViewport, rightContentHeight, rightMaxScroll,
                styleHeaderY, styleButtons, divider1Y, copyHeaderY, copyLineButton, copyAllButton,
                divider2Y, actionHeaderY, centerTextButton, clearLineButton, formatMemoryButton, collapseButton,
                previewBar, togglePill, toastCenterX, toastBottomY
        );
    }

    /**
     * Returns a view of this layout whose right/style scrollable body controls are shifted upward by
     * {@code scrollPx}.
     */
    public PaletteLayout withRightScroll(int scrollPx) {
        int clamped = clampInt(scrollPx, 0, rightMaxScroll);
        if (clamped == 0) {
            return this;
        }
        int dy = -clamped;
        Rect[] shiftedStyles = new Rect[styleButtons.length];
        for (int i = 0; i < styleButtons.length; i++) {
            shiftedStyles[i] = styleButtons[i].offsetY(dy);
        }
        return new PaletteLayout(
                mode, canFitPanels, panelsVisible, compact, gradientMode, showSectionLabels, showRecentRow,
                doneButtonTop, centerButtonZone, signSafeZone, signBoardRect,
                unifiedPanel, unifiedTabSwitch, unifiedPaletteTab, unifiedStyleTab, unifiedCollapseButton, unifiedDividerY,
                leftPanel, leftViewport, leftContentHeight, leftMaxScroll,
                leftTitleX, leftTitleY, modeSwitch, solidTab, gradientTab,
                svBox, hueSlider, gradStartSlot, gradSwapButton, gradEndSlot, gradEditingLabelY, gradPreviewBar,
                colorPreview, hexInput, insertButton, presetLabelY, presetGrid, presetGap, recentLabelY, recentRow, recentGap,
                rightPanel, rightViewport, rightContentHeight, rightMaxScroll,
                styleHeaderY + dy,
                shiftedStyles,
                divider1Y + dy,
                copyHeaderY + dy,
                copyLineButton.offsetY(dy),
                copyAllButton.offsetY(dy),
                divider2Y + dy,
                actionHeaderY + dy,
                centerTextButton.offsetY(dy),
                clearLineButton.offsetY(dy),
                formatMemoryButton.offsetY(dy),
                collapseButton.offsetY(dy),
                previewBar, togglePill, toastCenterX, toastBottomY
        );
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
        if (max < min) {
            return min;
        }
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

    public boolean isDualPanel() {
        return mode == Mode.FULL || mode == Mode.COMPACT;
    }

    public boolean isUnifiedPanel() {
        return mode == Mode.UNIFIED_SINGLE;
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

    public Rect signBoardRect() {
        return signBoardRect;
    }

    public Rect unifiedPanel() {
        return unifiedPanel;
    }

    public Rect unifiedTabSwitch() {
        return unifiedTabSwitch;
    }

    public Rect unifiedPaletteTab() {
        return unifiedPaletteTab;
    }

    public Rect unifiedStyleTab() {
        return unifiedStyleTab;
    }

    public Rect unifiedCollapseButton() {
        return unifiedCollapseButton;
    }

    public int unifiedDividerY() {
        return unifiedDividerY;
    }

    public Rect leftPanel() {
        return leftPanel;
    }

    public Rect leftViewport() {
        return leftViewport;
    }

    public int leftContentHeight() {
        return leftContentHeight;
    }

    public int leftMaxScroll() {
        return leftMaxScroll;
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

    public Rect rightViewport() {
        return rightViewport;
    }

    public int rightContentHeight() {
        return rightContentHeight;
    }

    public int rightMaxScroll() {
        return rightMaxScroll;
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

    public Rect centerTextButton() {
        return centerTextButton;
    }

    public Rect clearLineButton() {
        return clearLineButton;
    }

    public Rect formatMemoryButton() {
        return formatMemoryButton;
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
